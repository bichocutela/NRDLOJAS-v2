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
