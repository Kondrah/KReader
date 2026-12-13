# KReader

Leitor de PDF e EPUB para Android, monocromático e inspirado em e-readers dedicados.
Tudo — interface **e conteúdo dos livros** — é exibido em preto, branco e tons de cinza. A única
exceção são as cores de grifo escolhidas pelo leitor (há também "Grafite", para manter tudo em cinza).
Funciona 100% offline (o app nem pede permissão de internet).

## Baixar

O APK pronto fica em [Releases](../../releases/latest): baixe o `KReader-<versão>.apk`.

Para instalar no celular: copie o APK para o aparelho e abra-o (permita "instalar apps de fontes desconhecidas"), ou via USB:

```bash
adb install KReader-1.0.0.apk
```

## Abrir no Android Studio

1. *File → Open…* e selecione esta pasta (`KReader`).
2. Aguarde o *Gradle Sync*. Requisitos: JDK 17+ (o Android Studio já inclui), Android SDK 36.
3. Execute a configuração `app` em um aparelho ou emulador.

## Compilar pela linha de comando

```bash
./gradlew assembleDebug
```

```bash
./gradlew assembleRelease
```

No Windows use `gradlew.bat`. Saídas:

- `app/build/outputs/apk/debug/app-debug.apk`
- `app/build/outputs/apk/release/app-release.apk`

Testes unitários: `./gradlew testDebugUnitTest`.

### Assinatura (release)

**No GitHub Actions** (`.github/workflows/android.yml`): o workflow monta o `keystore.properties` a partir
dos segredos do repositório e gera o APK release assinado. Segredos necessários: `KEYSTORE_BASE64`
(a chave em base64), `KEYSTORE_PASSWORD`, `KEY_ALIAS` e `KEY_PASSWORD`. Sem eles, o workflow ainda
compila e testa, mas não publica APK.

**No seu computador:** copie `keystore.properties.example` para `keystore.properties`, aponte para a sua
chave e preencha as senhas. Sem esse arquivo, a release é assinada com a chave de debug.

Guarde um backup da chave e das senhas: sem a mesma chave, versões novas não atualizam por cima das
instaladas.

## Tecnologias

- Kotlin 2.2, Jetpack Compose (Material 3 com paleta 100% neutra), Navigation Compose
- Room (livros, posição, favoritos, grifos, anotações) e DataStore (configurações)
- `android.graphics.pdf.PdfRenderer` (nativo) para renderizar PDFs
- pdfbox-android para extrair texto (busca) e o sumário embutido dos PDFs
- Parser EPUB próprio (zip + OPF + nav/NCX) com jsoup; paginação com `StaticLayout`
- Gradle 8.14 (wrapper incluso), AGP 8.13, compileSdk/targetSdk 36, minSdk 26 (Android 8.0+)

## Estrutura

```
app/src/main/java/com/kreader/
├── KReaderApp.kt, MainActivity.kt, AppContainer.kt   # entrada, teclas de volume, "Abrir com", dependências
├── navigation/AppNavHost.kt        # rotas: biblioteca, leitor, configurações; reabre o último livro
├── data/
│   ├── db/                         # Room: BookEntity, BookmarkEntity, DAOs, AppDatabase
│   └── settings/                   # DataStore: AppSettings, SettingsRepository
├── library/                        # importação (BookImporter), armazenamento, repositório, tela da biblioteca
├── render/                         # Grayscale (conversão p/ cinza), PdfDocumentRenderer, PageCache (LRU)
├── epub/                           # EpubArchive, EpubPackage (OPF/sumário), ChapterBuilder (XHTML→texto),
│                                   # EpubDocument (paginação), spans e imagens em cinza
├── search/                         # TextSearch (sem acento/maiúsculas), PdfTextIndex (texto + sumário do PDF),
│                                   # PdfTextGeometry (posição de cada caractere do PDF)
├── knowledge/                      # âncoras, palavras, rastreamento do dedo, geometria (sem Android; testado),
│   └── ui/                         # KnowledgePanel/Screen (central do livro), AnnotationEditor
├── reader/                         # ReaderViewModel, ReaderScreen, PageTurner (animações), PdfPageView (zoom),
│                                   # EpubPageView, ReaderMenu, ReaderSheets (sumário/busca/aparência),
│                                   # MarkerController (gestos), AnnotationLayer (grifos), SelectionToolbar
├── settings/SettingsScreen.kt      # configurações globais
└── ui/                             # tema monocromático, tipografia, componentes reutilizáveis
```

## Como o conteúdo vira escala de cinza

- **PDF:** cada página é renderizada pelo `PdfRenderer` em ARGB e convertida em luminância
  (pesos Rec. 601, os mesmos do `ColorMatrix.setSaturation(0)`). O resultado é guardado como bitmap
  `ALPHA_8` ("quantidade de tinta") e desenhado tingido com a cor do tema. Isso garante R = G = B em
  todo pixel, permite o modo escuro invertido sem custo e usa 4× menos memória por página.
- **EPUB:** o CSS de cor do livro é ignorado; o texto usa a tinta do tema e as imagens passam por
  `ColorMatrix` de saturação zero (invertida no modo escuro). Capas também são salvas em cinza.
- O arquivo original nunca é alterado.

## Funcionalidades

- Biblioteca em grade ou lista, capas em cinza, progresso, última página, "Continuar lendo",
  "Lidos recentemente" (histórico), ordenação, remoção com confirmação.
- Importação múltipla pelo seletor do Android e "Abrir com KReader" a partir de outros apps.
  O arquivo é copiado para o armazenamento privado do app (continua legível mesmo se o original sumir).
- Leitor PDF e EPUB em tela cheia; número da página e seção no rodapé.
- Virar página por toque nas laterais, swipe ou teclas de volume. Animação "Folha" (padrão): a página
  é dobrada fisicamente ao longo de um vinco que acompanha o dedo, mostrando o verso do papel e
  revelando a próxima página por baixo, com sombras dinâmicas (`reader/PageCurl.kt`). Também há
  "Deslizar" e "Nenhuma" (estilo e-ink); velocidade ajustável.
- Som suave de papel ao virar (desligável), tocado uma única vez por troca confirmada.
- Menu de leitura (toque no centro) que some sozinho: voltar, busca, marcador, posição, controle
  deslizante de páginas, sumário, marcadores e aparência.
- Posição salva a cada página; ao reabrir o app volta exatamente onde parou.
- EPUB: fonte serifada/sem serifa, tamanho, entrelinhas, margens, texto justificado com hifenização;
  ao mudar a tipografia o livro é repaginado mantendo o trecho atual. Configurações salvas por livro.
- PDF: recorte automático de margens brancas, zoom por pinça com nova renderização nítida da região.
- Tema claro/escuro/sistema, contraste alto, brilho próprio, manter tela ligada, travar orientação.
- Busca sem acentos e sem diferenciar maiúsculas; o texto do PDF é extraído uma vez e guardado em cache.
- Desempenho: só três páginas compostas por vez, cache LRU limitado por bytes, pré-carregamento
  das páginas vizinhas, PDFs nunca são carregados inteiros na memória.

## Grifos, anotações e favoritos

| Gesto | O que acontece |
|---|---|
| Toque | Como sempre (vira a página ou abre o menu); sobre um grifo ou indicador, abre as opções dele |
| Deslize rápido | Vira a página: ele se move antes do tempo de pressão, então nunca vira grifo |
| Pressionar o texto e arrastar | Marca-texto: destaca enquanto o dedo passa e salva ao soltar |
| Pressionar o texto e soltar | Seleciona a palavra, com alças e barra (grifar, anotar, copiar, enviar, marcar) |
| Mouse, caneta ou **modo marca-texto** (ícone no menu) | Arrastar sobre o texto grifa direto, sem segurar |
| Segurar abaixo da última linha ou acima da primeira | Continua o grifo na página vizinha (EPUB, mesmo capítulo) |

- **Central do livro:** ícone "Anotações" no menu de leitura, ou "Grifos e anotações" no menu do livro na
  biblioteca. Reúne grifos, anotações, favoritos e marcações, com filtros por tipo e cor, pesquisa sem
  acentos e ordenação; tocar em um item volta ao ponto exato.
- **Geometria:** o destaque vem das posições reais dos caracteres (`StaticLayout` no EPUB, glifos do
  PDFBox no PDF), nunca do traço do dedo. Fica em uma camada abaixo da tinta e não altera a paginação.
- **Âncoras:** capítulo e deslocamento mais o trecho com seu contexto, independentes de página, fonte ou
  tela. No PDF, as caixas ficam salvas em pontos, que não mudam com zoom ou recorte.
- **Independência:** excluir uma anotação não afeta o grifo, e excluir o grifo mantém a anotação.
  Pintar sobre um grifo o funde com o novo, sem empilhar camadas.

## Limitações conhecidas

- **Grifos em PDF:** só funcionam com camada de texto (digitalizados aceitam favoritos e anotações de
  página) e não atravessam páginas. A ordem de seleção segue a do arquivo; PDFs mal estruturados
  podem selecionar em ordem estranha.
- **Grifos em EPUB:** não atravessam capítulos. A correção de justificação vale para texto da esquerda
  para a direita alinhado normalmente.

- **PDF digitalizado (só imagem)** não tem camada de texto: a busca avisa isso. Não há OCR;
  `PdfTextIndex` é o ponto para plugar um motor de OCR offline no futuro.
- **PDF protegido por senha** não é suportado (limitação do `PdfRenderer`).
- **EPUB:** o CSS do livro é ignorado de propósito (tipografia do leitor prevalece); tabelas complexas
  são linearizadas; links internos e notas de rodapé não são clicáveis; EPUBs com DRM não abrem.
  Livros muito grandes podem levar alguns segundos para paginar ao abrir ou mudar a fonte.
- Em PDFs, tamanho de fonte/entrelinhas/margens não se aplicam (o texto é parte da imagem da página);
  use o recorte de margens e o zoom.
- A dobra da página é plana (reflexão ao longo do vinco com sombreamento), não uma malha 3D
  cilíndrica; isso mantém a animação leve e fluida em qualquer celular.

## Licença

O código do KReader está sob a [licença MIT](LICENSE). As bibliotecas de terceiros têm as próprias licenças, listadas em [THIRD_PARTY_LICENSES.md](THIRD_PARTY_LICENSES.md).
