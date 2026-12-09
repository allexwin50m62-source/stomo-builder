#!/usr/bin/env bash
set -euo pipefail

ROOT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")/../.." && pwd)"
ROMTOOL="$ROOT_DIR/app/src/main/assets/scripts/romtool.sh"
TEST_ROOT="$(mktemp -d)"
trap 'rm -rf "$TEST_ROOT"' EXIT

TOOLS="$TEST_ROOT/tools"
mkdir -p "$TOOLS" "$TEST_ROOT/tmp" "$TEST_ROOT/source"
export TEST_TOOLS="$TOOLS"
export TEST_CALLS="$TEST_ROOT/calls"
export TEST_REAL_STAT="$(command -v stat)"
touch "$TEST_CALLS"

cat > "$TOOLS/write-signature" <<'SH'
#!/bin/sh
FORMAT="$1"
IMAGE="$2"
: > "$IMAGE"
case "$FORMAT" in
  erofs) printf '\342\341\365\340' | dd of="$IMAGE" bs=1 seek=1024 conv=notrunc 2>/dev/null ;;
  ext4) printf '\123\357' | dd of="$IMAGE" bs=1 seek=1080 conv=notrunc 2>/dev/null ;;
  f2fs) printf '\020\040\365\362' | dd of="$IMAGE" bs=1 seek=1024 conv=notrunc 2>/dev/null ;;
  *) exit 1 ;;
esac
truncate -s 4096 "$IMAGE"
SH

cat > "$TOOLS/id" <<'SH'
#!/bin/sh
printf '1001\n'
SH

cat > "$TOOLS/stat" <<'SH'
#!/bin/sh
if [ -n "${TEST_STAT_FAIL_PATH:-}" ] && [ "$3" = "$TEST_STAT_FAIL_PATH" ]; then
  exit 1
fi
if [ "$1" = "-c" ] && [ "$2" = "%s" ] && [ -f "$3" ]; then
  image_size="$(wc -c < "$3" | tr -d '[:space:]')"
  if [ "$image_size" -gt 2147483647 ]; then
    printf '0\n'
    exit 0
  fi
fi
exec "$TEST_REAL_STAT" "$@"
SH

cat > "$TOOLS/store-tree" <<'SH'
#!/bin/sh
image="$1"
source="$2"
tar -cf "$image.payload" -C "$source" .
cat "$image.payload" >> "$image"
rm -f "$image.payload"
size="$(stat -c '%s' "$image")"
truncate -s "$(( (size + 4095) / 4096 * 4096 ))" "$image"
SH

cat > "$TOOLS/extract-tree" <<'SH'
#!/bin/sh
image="$1"
output="$2"
if [ -s "$image" ] && [ "$(dd if="$image" bs=4096 skip=1 count=1 2>/dev/null | wc -c)" -gt 0 ]; then
  mkdir -p "$output"
  dd if="$image" bs=4096 skip=1 count=16 2>/dev/null | tar -xpf - -C "$output"
fi
SH

cat > "$TOOLS/extract.erofs" <<'SH'
#!/bin/sh
printf 'extract.erofs\n' >> "$TEST_CALLS"
image=""
output=""
while [ $# -gt 0 ]; do
  case "$1" in
    -i) image="$2"; shift ;;
    -o) output="$2"; shift ;;
  esac
  shift
done
if [ -n "${TEST_EXTRACT_ROOT:-}" ]; then
  mkdir -p "$output/$TEST_EXTRACT_ROOT"
  "$TEST_TOOLS/extract-tree" "$image" "$output/$TEST_EXTRACT_ROOT"
else
  "$TEST_TOOLS/extract-tree" "$image" "$output"
fi
if [ "${TEST_EXTRACT_METADATA:-0}" = 1 ]; then
  image_name="${image##*/}"
  image_name="${image_name%.img}"
  mkdir -p "$output/config"
  printf 'contexts\n' > "$output/config/${image_name}_file_contexts"
  printf 'fs config\n' > "$output/config/${image_name}_fs_config"
  printf 'fs options\n' > "$output/config/${image_name}_fs_options"
fi
if [ "${TEST_DROP_EMPTY_DIRS:-0}" = 1 ]; then
  find "$output" -depth -type d -empty -delete
fi
SH

cat > "$TOOLS/extract.f2fs" <<'SH'
#!/bin/sh
printf 'extract.f2fs\n' >> "$TEST_CALLS"
output="$2"
image="$3"
"$TEST_TOOLS/extract-tree" "$image" "$output"
SH

cat > "$TOOLS/debugfs" <<'SH'
#!/bin/sh
printf 'debugfs\n' >> "$TEST_CALLS"
request="$2"
image="$3"
output="${request##* }"
"$TEST_TOOLS/extract-tree" "$image" "$output"
SH

cat > "$TOOLS/simg2img" <<'SH'
#!/bin/sh
printf 'simg2img\n' >> "$TEST_CALLS"
"$TEST_TOOLS/write-signature" erofs "$2"
SH

cat > "$TOOLS/mkfs.erofs" <<'SH'
#!/bin/sh
previous=""
last=""
fsconfig=""
mount_point=""
for arg do
  previous="$last"
  last="$arg"
  case "$arg" in
    --fs-config-file=*) fsconfig="${arg#*=}" ;;
    --mount-point=*) mount_point="${arg#*=}" ;;
  esac
done
printf 'mkfs.erofs %s\n' "$*" >> "$TEST_CALLS"
mount_name="${mount_point#/}"
test -n "$fsconfig"
if [ "${TEST_EXPECT_FS_CONFIG:-0}" = 1 ]; then
  grep -Fxq '/system/bin/init 0 0 0750 capabilities=0x1' "$fsconfig"
else
  grep -Fq ' 0 0 ' "$fsconfig"
  grep -Fxq "/ 0 0 0755" "$fsconfig"
  grep -Fxq "/$mount_name 0 0 0755" "$fsconfig"
  grep -Eq "^/$mount_name/file with space\.txt [0-9]+ [0-9]+ 0644$" "$fsconfig"
fi
"$TEST_TOOLS/write-signature" erofs "$previous"
"$TEST_TOOLS/store-tree" "$previous" "$last"
SH

cat > "$TOOLS/mke2fs" <<'SH'
#!/bin/sh
previous=""
last=""
for arg do previous="$last"; last="$arg"; done
printf 'mke2fs %s\n' "$*" >> "$TEST_CALLS"
"$TEST_TOOLS/write-signature" ext4 "$previous"
SH

cat > "$TOOLS/img2simg" <<'SH'
#!/bin/sh
printf 'img2simg %s\n' "$*" >> "$TEST_CALLS"
cp "$1" "$2"
SH

cat > "$TOOLS/resize2fs" <<'SH'
#!/bin/sh
printf 'resize2fs %s\n' "$*" >> "$TEST_CALLS"
SH

cat > "$TOOLS/e2fsdroid" <<'SH'
#!/bin/sh
printf 'e2fsdroid %s\n' "$*" >> "$TEST_CALLS"
fsconfig=""
previous=""
for arg do
  [ "$previous" = -C ] && fsconfig="$arg"
  previous="$arg"
done
grep -Fxq '/ 0 0 0755' "$fsconfig"
grep -Fxq '/packed-ext4 0 0 0755' "$fsconfig"
source=""
image=""
previous=""
for arg do
  [ "$previous" = -f ] && source="$arg"
  previous="$arg"
  image="$arg"
done
"$TEST_TOOLS/store-tree" "$image" "$source"
SH

cat > "$TOOLS/e2fsck" <<'SH'
#!/bin/sh
exit "${TEST_E2FSCK_EXIT:-0}"
SH

cat > "$TOOLS/mkfs.f2fs" <<'SH'
#!/bin/sh
printf 'mkfs.f2fs %s\n' "$*" >> "$TEST_CALLS"
for arg do last="$arg"; done
"$TEST_TOOLS/write-signature" f2fs "$last"
SH

cat > "$TOOLS/sload_f2fs" <<'SH'
#!/bin/sh
printf 'sload_f2fs %s\n' "$*" >> "$TEST_CALLS"
fsconfig=""
previous=""
for arg do
  [ "$previous" = -C ] && fsconfig="$arg"
  previous="$arg"
done
grep -Fxq '/ 0 0 0755' "$fsconfig"
grep -Fxq '/packed-f2fs 0 0 0755' "$fsconfig"
source=""
image=""
previous=""
for arg do
  [ "$previous" = -f ] && source="$arg"
  previous="$arg"
  image="$arg"
done
"$TEST_TOOLS/store-tree" "$image" "$source"
SH

chmod +x "$TOOLS"/*

make_image() {
  "$TOOLS/write-signature" "$1" "$2"
}

printf 'test\n' > "$TEST_ROOT/source/file with space.txt"
mkdir -p "$TEST_ROOT/source/etc"
mkdir -p "$TEST_ROOT/source/empty/nested"
printf 'ro.product.name=stomo\n' > "$TEST_ROOT/source/etc/build.prop"

for filesystem in erofs ext4 f2fs; do
  image="$TEST_ROOT/$filesystem.img"
  make_image "$filesystem" "$image"
  detected="$(TOOLS="$TOOLS" TMPDIR="$TEST_ROOT/tmp" sh "$ROMTOOL" detect "$image")"
  test "$detected" = "$filesystem"

  output="$TEST_ROOT/unpacked-$filesystem"
  unpack_log="$(TOOLS="$TOOLS" TMPDIR="$TEST_ROOT/tmp" sh "$ROMTOOL" unpack "$image" "$output")"
  grep -Fxq "ROMTOOL_FS=$filesystem" <<< "$unpack_log"

  TOOLS="$TOOLS" TMPDIR="$TEST_ROOT/tmp" \
    sh "$ROMTOOL" pack "$TEST_ROOT/source" "$filesystem" "$TEST_ROOT/packed-$filesystem.img" \
      --raw >/dev/null
  packed_type="$(TOOLS="$TOOLS" TMPDIR="$TEST_ROOT/tmp" sh "$ROMTOOL" detect "$TEST_ROOT/packed-$filesystem.img")"
  test "$packed_type" = "$filesystem"
  validate_log="$(TEST_DROP_EMPTY_DIRS="$([ "$filesystem" = erofs ] && echo 1 || echo 0)" \
    TOOLS="$TOOLS" TMPDIR="$TEST_ROOT/tmp" \
    sh "$ROMTOOL" validate "$TEST_ROOT/source" "$filesystem" "$TEST_ROOT/packed-$filesystem.img")"
  grep -Fxq "ROMTOOL_VALIDATE=OK" <<< "$validate_log"
done

cp "$TEST_ROOT/packed-erofs.img" "$TEST_ROOT/product_a.img"
TEST_EXTRACT_ROOT=product_a TOOLS="$TOOLS" TMPDIR="$TEST_ROOT/tmp" \
  sh "$ROMTOOL" unpack "$TEST_ROOT/product_a.img" "$TEST_ROOT/unpacked-product" product >/dev/null
test -f "$TEST_ROOT/unpacked-product/file with space.txt"
test -f "$TEST_ROOT/unpacked-product/etc/build.prop"
test ! -e "$TEST_ROOT/unpacked-product/product_a"

TEST_EXTRACT_ROOT=product TOOLS="$TOOLS" TMPDIR="$TEST_ROOT/tmp" \
  sh "$ROMTOOL" unpack "$TEST_ROOT/product_a.img" "$TEST_ROOT/unpacked-product-logical" product >/dev/null
test -f "$TEST_ROOT/unpacked-product-logical/etc/build.prop"
test ! -e "$TEST_ROOT/unpacked-product-logical/product"

mkdir -p "$TEST_ROOT/system-source/system/bin" "$TEST_ROOT/system-source/system/etc"
mkdir -p "$TEST_ROOT/system-source/product" "$TEST_ROOT/system-source/system_ext"
mkdir -p "$TEST_ROOT/system-source/system_dlkm" "$TEST_ROOT/system-source/vendor"
printf 'init\n' > "$TEST_ROOT/system-source/system/bin/init"
chmod 0754 "$TEST_ROOT/system-source/system/bin/init"
printf 'ro.product.name=stomo\n' > "$TEST_ROOT/system-source/system/etc/build.prop"
printf 'ro.product.name=stomo\n' > "$TEST_ROOT/system-source/system/build.prop"
TOOLS="$TOOLS" TMPDIR="$TEST_ROOT/tmp" \
  sh "$ROMTOOL" pack "$TEST_ROOT/system-source" erofs "$TEST_ROOT/system.img" \
    --raw --mountpoint system >/dev/null
system_output="$TEST_ROOT/unpacked-system"
system_unpack_log="$(TOOLS="$TOOLS" TMPDIR="$TEST_ROOT/tmp" \
  sh "$ROMTOOL" unpack "$TEST_ROOT/system.img" "$system_output" system)"
grep -Fq "mantendo diretório $system_output/system" <<< "$system_unpack_log"
test -x "$system_output/system/bin/init"
test -f "$system_output/system/etc/build.prop"
test -d "$system_output/product"
test -d "$system_output/system_ext"
test -d "$system_output/system_dlkm"
test -d "$system_output/vendor"
if ! TEST_EXTRACT_ROOT=system TOOLS="$TOOLS" TMPDIR="$TEST_ROOT/tmp" \
  sh "$ROMTOOL" validate "$TEST_ROOT/system-source" erofs "$TEST_ROOT/system.img" \
    >"$TEST_ROOT/system-validation.log" 2>&1; then
  cat "$TEST_ROOT/system-validation.log" >&2
  exit 1
fi
grep -Fxq "ROMTOOL_VALIDATE=OK" "$TEST_ROOT/system-validation.log"

TOOLS="$TOOLS" TMPDIR="$TEST_ROOT/tmp" \
  sh "$ROMTOOL" pack "$TEST_ROOT/source" erofs "$TEST_ROOT/product.img" \
    --raw --mountpoint product >/dev/null
grep -q '^mkfs.erofs .*--mount-point=/product ' "$TEST_CALLS"

original_fs_config="$TEST_ROOT/system_a_fs_config"
original_file_contexts="$TEST_ROOT/system_a_file_contexts"
printf '/system/bin/init 0 0 0750 capabilities=0x1\n' > "$original_fs_config"
printf '/system/bin/init u:object_r:init_exec:s0\n' > "$original_file_contexts"
TEST_EXPECT_FS_CONFIG=1 TOOLS="$TOOLS" TMPDIR="$TEST_ROOT/tmp" \
  sh "$ROMTOOL" pack "$TEST_ROOT/source" erofs "$TEST_ROOT/fsconfig-preserved.img" \
    --raw --mountpoint system --fsconfig "$original_fs_config" \
    --contexts "$original_file_contexts" >/dev/null
grep -Fq -- "--fs-config-file=$original_fs_config" "$TEST_CALLS"
grep -Fq -- "--file-contexts=$original_file_contexts" "$TEST_CALLS"

erofs_uuid="6ba9d6bf-a19e-5366-a66d-6f12f49f99eb"
TOOLS="$TOOLS" TMPDIR="$TEST_ROOT/tmp" \
  sh "$ROMTOOL" pack "$TEST_ROOT/source" erofs "$TEST_ROOT/erofs-options.img" \
    --raw --comp lz4 --level 4 --uuid "$erofs_uuid" >/dev/null
grep -Fq "mkfs.erofs" "$TEST_CALLS"
grep -Fq -- "-zlz4,4" "$TEST_CALLS"
grep -Fq -- "-U $erofs_uuid" "$TEST_CALLS"

TOOLS="$TOOLS" TMPDIR="$TEST_ROOT/tmp" \
  sh "$ROMTOOL" pack "$TEST_ROOT/source" ext4 "$TEST_ROOT/ext4-rw.img" \
    --raw --rw --size 8192 --mountpoint packed-ext4 >/dev/null
rw_mke2fs_call="$(grep '^mke2fs .* -L packed-ext4 ' "$TEST_CALLS" | tail -n 1)"
grep -Fq -- "-b 4096" <<< "$rw_mke2fs_call"
if grep -Fq -- "-O ^has_journal" <<< "$rw_mke2fs_call"; then
  echo "[ERRO] romtool applied read-only ext4 features in read/write mode." >&2
  exit 1
fi
grep -Eq '[[:space:]]2$' <<< "$rw_mke2fs_call"

TOOLS="$TOOLS" TMPDIR="$TEST_ROOT/tmp" \
  sh "$ROMTOOL" pack "$TEST_ROOT/source" ext4 "$TEST_ROOT/ext4-shrink.img" \
    --raw --shrink --mountpoint packed-ext4 >/dev/null
grep -Fq 'resize2fs -M ' "$TEST_CALLS"

TOOLS="$TOOLS" TMPDIR="$TEST_ROOT/tmp" \
  sh "$ROMTOOL" pack "$TEST_ROOT/source" erofs "$TEST_ROOT/erofs-sparse.img" --sparse >/dev/null
grep -Fq 'img2simg ' "$TEST_CALLS"
test -s "$TEST_ROOT/erofs-sparse.img"
if grep -q '^mkfs.erofs .* -C ' "$TEST_CALLS"; then
  echo "[ERRO] romtool alterou o tamanho padrão de cluster EROFS." >&2
  exit 1
fi

for vbmeta_case in "verity 1" "verification 2" "both 3"; do
  set -- $vbmeta_case
  vbmeta_mode="$1"
  expected_flags="$2"
  vbmeta_image="$TEST_ROOT/vbmeta-$vbmeta_mode.img"
  printf 'AVB0' > "$vbmeta_image"
  truncate -s 256 "$vbmeta_image"
  printf '\000' | dd of="$vbmeta_image" bs=1 seek=123 conv=notrunc 2>/dev/null
  ROMTOOL_NO_BACKUP=1 TOOLS="$TOOLS" TMPDIR="$TEST_ROOT/tmp" \
    sh "$ROMTOOL" vbmeta "$vbmeta_mode" "$vbmeta_image" >/dev/null
  actual_flags="$(od -An -tu1 -j123 -N1 "$vbmeta_image" | tr -d '[:space:]')"
  test "$actual_flags" = "$expected_flags"
done

if grep -q '^mke2fs .*shared_blocks' "$TEST_CALLS" ||
  grep -q '^e2fsdroid .* -s ' "$TEST_CALLS"; then
  echo "[ERRO] romtool enabled ext4 shared-block features by default." >&2
  exit 1
fi
if grep -q '^mkfs.f2fs .*compression' "$TEST_CALLS"; then
  echo "[ERRO] romtool enabled the optional F2FS compression feature by default." >&2
  exit 1
fi

TEST_E2FSCK_EXIT=1 TOOLS="$TOOLS" TMPDIR="$TEST_ROOT/tmp" \
  sh "$ROMTOOL" pack "$TEST_ROOT/source" ext4 "$TEST_ROOT/ext4-fsck-corrected.img" --raw >/dev/null
if TEST_E2FSCK_EXIT=4 TOOLS="$TOOLS" TMPDIR="$TEST_ROOT/tmp" \
  sh "$ROMTOOL" pack "$TEST_ROOT/source" ext4 "$TEST_ROOT/ext4-fsck-failed.img" --raw >/dev/null 2>&1; then
  echo "[ERRO] romtool accepted an ext4 filesystem check with uncorrected errors." >&2
  exit 1
fi

mkdir "$TEST_ROOT/wrong-source"
printf 'different\n' > "$TEST_ROOT/wrong-source/not-in-image"
if TOOLS="$TOOLS" TMPDIR="$TEST_ROOT/tmp" \
  sh "$ROMTOOL" validate "$TEST_ROOT/wrong-source" erofs "$TEST_ROOT/packed-erofs.img" \
    >"$TEST_ROOT/wrong-source.log" 2>&1; then
  echo "[ERRO] romtool validate accepted a tree that differs from the packed image." >&2
  exit 1
fi
grep -Fq "caminho ausente na imagem: ./not-in-image" "$TEST_ROOT/wrong-source.log"

if TEST_STAT_FAIL_PATH="file with space.txt" TOOLS="$TOOLS" TMPDIR="$TEST_ROOT/tmp" \
  sh "$ROMTOOL" pack "$TEST_ROOT/source" erofs "$TEST_ROOT/stat-failed.img" --raw \
    >"$TEST_ROOT/stat-failed.log" 2>&1; then
  echo "[ERRO] romtool pack ignored a failure to read source permissions." >&2
  exit 1
fi
grep -Fq "não foi possível ler proprietário e permissões de file with space.txt" \
  "$TEST_ROOT/stat-failed.log"

metadata_output="$TEST_ROOT/unpacked-erofs-metadata"
TEST_EXTRACT_METADATA=1 TOOLS="$TOOLS" TMPDIR="$TEST_ROOT/tmp" \
  sh "$ROMTOOL" unpack "$TEST_ROOT/erofs.img" "$metadata_output" product >/dev/null
test -f "$metadata_output.romtool-metadata/erofs_file_contexts"
test -f "$metadata_output.romtool-metadata/erofs_fs_config"
test -f "$metadata_output.romtool-metadata/erofs_fs_options"
test ! -e "$metadata_output/config"
TEST_EXTRACT_METADATA=1 TOOLS="$TOOLS" TMPDIR="$TEST_ROOT/tmp" \
  sh "$ROMTOOL" validate "$TEST_ROOT/source" erofs "$TEST_ROOT/packed-erofs.img" \
    >"$TEST_ROOT/metadata-validation.log" 2>&1
grep -Fxq "ROMTOOL_VALIDATE=OK" "$TEST_ROOT/metadata-validation.log"

chmod 0600 "$TEST_ROOT/source/file with space.txt"
if TOOLS="$TOOLS" TMPDIR="$TEST_ROOT/tmp" \
  sh "$ROMTOOL" validate "$TEST_ROOT/source" erofs "$TEST_ROOT/packed-erofs.img" >/dev/null 2>&1; then
  echo "[ERRO] romtool validate accepted permissions that differ from the packed image." >&2
  exit 1
fi
chmod 0644 "$TEST_ROOT/source/file with space.txt"

sparse_image="$TEST_ROOT/sparse.img"
printf '\072\377\046\355' > "$sparse_image"
sparse_type="$(TOOLS="$TOOLS" TMPDIR="$TEST_ROOT/tmp" sh "$ROMTOOL" detect "$sparse_image")"
test "$sparse_type" = erofs
grep -q '^simg2img$' "$TEST_CALLS"

large_image="$TEST_ROOT/large-erofs.img"
cp "$TEST_ROOT/packed-erofs.img" "$large_image"
truncate -s 3221225472 "$large_image"
mkdir -p "$TEST_ROOT/large-source/product"
if large_validation_log="$(TOOLS="$TOOLS" TMPDIR="$TEST_ROOT/tmp" \
  sh "$ROMTOOL" validate "$TEST_ROOT/large-source/product" erofs "$large_image" 2>&1)"; then
  echo "[ERRO] romtool validate accepted a product tree without build.prop." >&2
  exit 1
fi
grep -Fq "partição product não contém build.prop após recompilação" <<< "$large_validation_log"
if grep -Fq "imagem recompilada vazia" <<< "$large_validation_log"; then
  echo "[ERRO] romtool rejected a nonempty image larger than 2 GiB." >&2
  exit 1
fi

grep -q '^mkfs.erofs ' "$TEST_CALLS"
grep -q '^mke2fs ' "$TEST_CALLS"
grep -q '^e2fsdroid ' "$TEST_CALLS"
grep -q '^mkfs.f2fs ' "$TEST_CALLS"
grep -q '^sload_f2fs ' "$TEST_CALLS"

vbmeta="$TEST_ROOT/vbmeta image.img"
dd if=/dev/zero of="$vbmeta" bs=256 count=1 status=none
printf 'AVB0' | dd of="$vbmeta" conv=notrunc status=none
ROMTOOL_NO_BACKUP=1 TOOLS="$TOOLS" TMPDIR="$TEST_ROOT/tmp" \
  sh "$ROMTOOL" vbmeta both "$vbmeta" >/dev/null
test ! -e "$vbmeta.bak"
test "$(od -An -tu1 -j123 -N1 "$vbmeta" | tr -d ' ')" = 3

echo "[OK] romtool.sh detect, unpack, pack EROFS/EXT4/F2FS and VBMeta passed."
