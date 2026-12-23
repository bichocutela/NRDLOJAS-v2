# Modernização Android NRD — roteiro incremental

A distribuição normal continua com **minSdk 24 (Android 7), compileSdk 36.1 e targetSdk 36**, os nove temas, identificação do APK, assinatura, dados Room e permissões existentes. Não introduzir caminhos específicos para marcas nem exigir que o usuário desative as otimizações de bateria. A implementação deve consultar as capacidades do sistema, oferecer alternativas quando um launcher não suportar um recurso e conservar as permissões e os dados atuais.

## Primeira etapa: desempenho e compatibilidade

- A busca local mantém o ranking existente: código completo, início e trecho do código, texto, palavras, acentos e termos separados por `#`. Compila as expressões regulares uma vez, tokeniza os parâmetros da busca uma vez e executa a classificação fora da thread de UI. Consultar Preços continua com a fonte e permissões existentes. O widget de códigos não consulta preços e distingue catálogo vazio de busca sem resultado, sem uma segunda leitura integral da tabela.
- Os widgets usam uma versão reduzida e visualmente equivalente da logo oficial (300 × 169 em vez de 1672 × 941); a arte original das demais telas não muda. Isso reduz o volume de pixels decodificados nos widgets e na janela compacta.
- O NRD já adapta seus efeitos de vidro segundo a memória disponível e o indicador `isLowRamDevice`, independentemente da marca. Mantemos essa regra. Os pontos de quebra da interface são baseados na largura da janela e não em marca ou modelo.
- A configuração `./gradlew -PnrdAndroid17Test=true testDebugUnitTest` compila e direciona somente a variante de teste ao SDK 37 (Android 17); requer instalar `platforms;android-37`. O modo opcional desabilita a variante release. O workflow **Android modern compatibility (debug only)** exercita essa configuração e simula frameworks Android 7/16. Isso **não é** teste em Android 17 físico e não comprova comportamento específico de One UI, HyperOS ou outros sistemas.
- A compilação/validação exploratória do Android 18 (API 38 beta) fica fora da distribuição estável. Testar a versão atual em um sistema beta antes de alterar o SDK, e só adotar APIs novas depois de estabilização.

## Matriz de verificação em dispositivos (pendente até execução e registro)

| Sistema | Cobertura prioritária |
| --- | --- |
| Samsung One UI | Launcher padrão, widgets, redimensionamento e rotação; barra de navegação e teclado; split-screen e DeX quando disponíveis; notificações e câmera. |
| Xiaomi/Redmi/POCO HyperOS | Launcher padrão e Smart Launcher se instalado; adicionar widgets manualmente quando a API de pin não existir; retorno de suspensão, notificações, atualização e câmera. |
| Motorola Hello UI/My UX | Launcher padrão, gesto voltar, teclado, câmera e compartilhamento; janela/rotação e notificações. |
| Google Pixel / Android padrão | Android 7–16 conforme dispositivo e emulador, Android 17 estável e Android 18 beta separado; limites de memória, tablet, dobráveis e janelas divididas. |
| OPPO/Realme/OnePlus e outros | Mesmo contrato: capacidades do launcher, permissões padrão, suspensão do processo, teclado, rotação, escala de fonte e fallback para ações indisponíveis. |

Em cada aparelho registrar modelo, versão do Android/ROM, versão NRD, launcher, orientação, dimensões da janela e resultado (passou/falhou/não executado). Usar conta e dados de teste, sem inserir, alterar ou expor folgas reais de colaboradores. Instalar a atualização sobre uma instalação de teste existente: conferir favoritos, histórico, catálogo, login, folgas, ponto, permissões de Consultar Preços, encartes offline, notificações e exportação de PDF. Testar widgets com teclado/câmera/X, edição manual de folgas, autorização, logout e troca de conta. Depois de fechar um processo, reabrir e confirmar os dados; não prometer atualização de fundo instantânea quando o SO adiar os trabalhos.

Layouts: 320/360/393/411dp, 600dp e 840dp+, orientação horizontal, fonte ampliada, gestos e navegação por três botões. Conferir os controles sem corte e que o banner não esconda a busca. Redimensionar janelas sem reiniciar pesquisas ou perder dados. Não mudar estilos aprovados sem prévia.

## Etapas seguintes (somente após a verificação)

1. Medir abertura/framerate em aparelho de referência com Macrobenchmark, gerar Baseline/Startup Profiles a partir dos percursos reais e comparar antes/depois. Um benchmark de JVM de ranking isolado não representa tempo de abertura real nem latência da API.
2. Atualizar Compose/Material por etapas, apresentar prévia Expressive e Foco e preservar demais temas. Prototipar lista/detalhe adaptativos sem alterar a tela compacta aprovada.
3. Avaliar Glance/RemoteCompose apenas para widgets compatíveis; manter RemoteViews e a janela atual como alternativas quando as novas APIs forem indisponíveis. Não prometer entrada de texto diretamente no host do launcher.
4. Em Android 17/18, testar a recuperação de trabalhos após pressão de memória e limites de Bitmap em widgets (a capa de encarte existente já é reduzida antes do envio). Rever as permissões explícitas de URI nos fluxos de PDF/imagem (já presentes no relatório de ponto e compartilhamento de ofertas). Não adotar SDK beta em produção.
5. Avaliar AppFunctions em uma prova de conceito sem expor preços restritos, banco de horas ou perfil sem suas verificações de autorização atuais.

Referências oficiais: [Android 17, configuração do SDK](https://developer.android.com/about/versions/17/setup-sdk), [mudanças no Android 17](https://developer.android.com/about/versions/17/behavior-changes-17), [Android 18 beta](https://developer.android.com/about/versions/18/), [interfaces adaptativas](https://developer.android.com/develop/adaptive-apps), [Baseline Profiles](https://developer.android.com/topic/performance/baselineprofiles/overview).

## Segunda etapa: prévias aprovadas (23/12/2026)

- Foco (Fosco) e Glass Expressivo mostram todas as categorias ativas em uma grade responsiva; três colunas em telefones com espaço suficiente, duas ou uma com janela pequena ou letras ampliadas. Padaria e categorias personalizadas mantêm a mesma ação e os ícones já aprovados. Os outros sete temas mantêm a faixa horizontal.
- Os cartões de Mais Utilizados nesses dois temas ganham largura adaptativa e códigos completos, mantendo rolagem, favoritos, fotos, pesquisa, unidade e diálogo de produto. Em Foco, bordas discretas e fundos opacos; em Glass Expressivo, tons de categoria e superfícies transparentes compatíveis com a configuração existente.
- A busca local da Home mostra lista/detalhe lado a lado em áreas úteis de pelo menos 840 × 240 dp nos dois temas aprovados. Seleção por código (não por posição) e consulta permanecem no ViewModel; o diálogo existente continua acessível para código de barras e edição autorizada. Em janelas menores, a lista e o diálogo originais continuam. Nenhuma troca de mecanismo de busca, API, permissões, banco ou favoritos.
- As prévias foram maquetes estáticas; o APK utiliza os fundos agendados e os dados reais atuais. Teste de renderização em dispositivos físicos e medição Macrobenchmark/Baseline Profiles continuam necessários. Não aumentar targetSdk em produção apenas para testar o beta do Android 18.

## Correção de teclado nos painéis de busca (23/12/2026)

- Em Categorias, o teclado abre ao tocar o campo. Em Pesquisar, a busca de preços (quando autorizada) ou local solicita foco após a folha abrir. O teclado é ocultado ao abrir produto, concluir pesquisa explícita ou tocar fora do campo, sem limpar texto/resultados, sem capturar o clique do produto e sem alterar sugestões, rolagem ou ações de câmera.
- A folha mantém a navegação enquanto o IME está visível: a primeira ação Voltar fecha o teclado e somente a próxima pode fechar a folha. A política de foco é por janela e desarma após o sistema informar ocultação.
- Testar em aparelhos reais Gboard, Samsung Keyboard e HyperOS (Android 7+, gestos e três botões): abrir categoria, digitar, tocar produto, voltar à lista, tocar campo, ocultar teclado com Voltar, conferir pesquisa intacta; repetir em Consultar Preços e no widget, com câmera e busca explícita. Os testes de toque simulados não substituem IME físico.
