# Stomo Builder (Android App)

App nativo em Kotlin + Jetpack Compose (Material You / Monet) para transformar Motorola Stock ROM em **Stomo ROM** diretamente no celular. O acesso root é obrigatório para extrair e compilar as imagens preservando permissões e atributos Android.

## Compilação 100% Automática via GitHub Actions

Você **não precisa baixar ou adicionar nenhum binário manualmente**. Cada push e pull request executa os testes unitários e compila as variantes Debug e Release no GitHub Actions:
1. O workflow `.github/workflows/build-apk.yml` testa e compila o Apktool atual do upstream, converte-o para DEX com `--min-api 35` e o inclui no APK para Android 15 ou superior.
2. Empacota as ferramentas ARM64 enviadas em `.github/patches` para EROFS, EXT4, F2FS, sparse, BusyBox e `lpmake`; baixa as ferramentas de suporte que não foram enviadas.
3. Executa os patches de `framework.jar` e `services.jar` usando os fixtures do diretório `extras/`.
4. Usa cache do Gradle e dos binários nativos e publica os artefatos `StomoBuilder-debug` e `StomoBuilder-release` na aba **Actions** do GitHub. Ao enviar uma tag `vX.Y.Z` correspondente à versão do app, também publica os APKs e seus hashes no GitHub Release.

As variantes Debug e Release são assinadas com a chave debug padrão do Android, então podem ser instaladas para testes. O Actions gera essa chave no runner; como ela não é uma chave permanente de distribuição, APKs de execuções diferentes podem não atualizar uma instalação existente. Para distribuição oficial com atualizações, configure uma keystore de release permanente como GitHub Actions Secrets; nunca armazene a chave ou suas senhas no repositório.

O APK usa o Apktool DEX produzido pelo workflow em `assets/bin/apktool.jar`; não mantém uma cópia antiga junto dos scripts. `framework.jar` e `services.jar` são entradas de teste e não são empacotados no aplicativo.
A recompilação dos JARs usa `dalvikvm` do Android; os heaps padrão são `-Xmx512m` para `services.jar` e `-Xmx768m` para `framework.jar`, ajustáveis nas opções do app. Os jobs do Apktool não são limitados.
Os avisos e textos de licença das ferramentas nativas ficam em `assets/licenses`. Os binários enviados não incluem revisões exatas nem o código-fonte correspondente; antes de distribuir APKs publicamente, publique também essas fontes e seus scripts de build.

O ícone do app é adaptativo e inclui uma camada monocromática para ícones temáticos do Android 13 ou superior.

## Patches de framework e services

O app usa o `extras/00-patch_stomo_unificado.sh` enviado, sem editar o arquivo original; a cópia nos assets é byte a byte idêntica. Como as configurações desse script são declarações fixas, cada build cria uma cópia temporária e substitui somente os valores dessas declarações conforme as opções selecionadas. O script original e seus métodos permanecem intactos.

As opções incluem os patches de captura de tela, Games Spoof v5, downgrade, assinatura e confiança runtime, além da lista `BYPASS_PACKAGES`, exclusões da busca, heaps de cada JAR, modo de verificação e limpeza de caches `.odex`/`.vdex`/`.art`/`.fsv_meta`. Os valores padrão correspondem aos valores do script: os métodos originalmente ativos continuam ativos e as duas limpezas e o bypass avançado de SigningDetails continuam desativados.
O app disponibiliza applets do BusyBox já empacotado no `PATH` do patch para suprir comandos que faltem na ROM; o `dalvikvm` vem do Android, e Apktool/ZIP são fornecidos pelo próprio app.

## Pacotes Stomo Base e Stomo Devices

Downloads: [Stomo Base](https://drive.google.com/drive/folders/1T54Qh6_FJrtXd5uB8K8-HIU57K32ZdrW?usp=sharing) · [Stomo Devices](https://drive.google.com/drive/folders/1T54Qh6_FJrtXd5uB8K8-HIU57K32ZdrW?usp=sharing).

Depois de selecionar os dois ZIPs, o app os extrai e abre uma janela para escolher a pasta `android_XX` do Stomo Base e a pasta do dispositivo no Stomo Devices. O conteúdo comum do Stomo Base (por exemplo, `product/`, `system/` e `system_ext/`) é aplicado a todos os aparelhos. Somente as variantes escolhidas são mescladas na raiz da ROM; os arquivos do dispositivo são aplicados por último para prevalecer em caso de conflito.

## Formato da saída

As imagens recompiladas são dimensionadas pelo conteúdo e pelos requisitos do filesystem, sem limite baseado no tamanho original da partição. Os scripts Fastboot gerados apagam e recriam as partições lógicas `_a` e `_b` no `fastbootd` com tamanho `1` antes de gravar as imagens; o Fastboot ajusta o tamanho ao conteúdo durante o flash. O aparelho ainda precisa ter espaço físico disponível nos grupos de partições de `super`; o app não pode aumentar a capacidade física desse armazenamento.

Na opção **Stock ROM**, selecione um ZIP ou uma pasta da Stock já extraída. Ao usar uma pasta, o app copia sua estrutura e encaminha `super.img`/sparsechunks para a etapa de mesclagem.

O app processa cópias de trabalho em `/data/STOMO/com.stomo.builder`: extrai a Stock e os pacotes Stomo Base/Devices nesse diretório, mescla `super`, desempacota somente `system_a`, `system_ext_a`, `product_a` e `vendor_a`, detecta e extrai EROFS/EXT4/F2FS com `romtool.sh`, executa os scripts habilitados pelas opções selecionadas, aplica os conteúdos Stomo selecionados, executa o script de wallpapers se ativado e recompila as quatro imagens pelo mesmo `romtool.sh` em formato Android sparse, dimensionadas pelo conteúdo. Os ZIPs e as pastas de entrada não são alterados; a extração mantém os modos POSIX registrados pelo arquivo ZIP. Por último, aplica o patch opcional nos vbmetas e recria o ZIP.

O ZIP final é salvo em `/sdcard/Download/STOMO_BUILD`; nenhum diretório decompilado é copiado para essa pasta. O ZIP contém os arquivos da Stock exceto `super.img`/sparsechunks, as quatro novas imagens `product.img`, `system.img`, `system_ext.img` e `vendor.img`, além dos scripts Fastboot `.sh`/`.bat` gerados pelos XML Motorola. Os scripts entram no `fastbootd`, apagam e recriam as quatro partições dos slots `_a` e `_b`, e gravam uma vez cada imagem na ordem `product`, `system`, `system_ext` e `vendor`, usando os nomes sem sufixo para o Fastboot selecionar o slot ativo. Os scripts param no primeiro comando Fastboot que falhar.

Cada build salva um log com data e hora em `/data/STOMO/com.stomo.builder/logs`, inclusive quando falha ou é cancelada. Se esse diretório não puder ser acessado, o app mantém uma cópia no armazenamento privado do aplicativo. Para evitar falhas da área de transferência com registros grandes, o botão de cópia limita o texto copiado ao trecho final; o arquivo completo permanece salvo no dispositivo.
O ZIP recebe o nome `Stomo-modelo-produto-versao-build-tip-FILESYSTEM-buildId-AAAAMMDD_HHMMSS.zip`, usando as propriedades de `product/etc/build.prop`; em imagens com sistemas de arquivos mistos, o campo lista cada tipo detectado.

Root é obrigatório e usado automaticamente durante a extração e a compilação. O app recompila EROFS, EXT4 e F2FS conforme o formato detectado em cada partição; as ferramentas nativas também incluem conversão sparse e patch de VBMeta.

Para reduzir o uso de armazenamento, o app remove os sparsechunks e imagens intermediárias assim que deixam de ser necessários. Após copiar as árvores decompiladas para a pasta de inspeção e criar o ZIP final, apaga o workspace e os caches extraídos de Stomo/Apktool; preserva o ZIP, a cópia de inspeção e não apaga os arquivos de origem escolhidos pelo usuário. A build pode ser pausada e retomada em pontos seguros do processamento.
