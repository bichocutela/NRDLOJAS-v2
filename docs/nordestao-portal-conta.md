# Conta pessoal Nordestão Pra Você no NRD

## Implementação segura

Nossas Lojas → **Login** abre a vitrine protegida no portal oficial (`https://pravoce.nordestao.com.br/showcase`) por Android Custom Tabs. Quando o navegador ainda não tem sessão, o próprio portal pede autenticação; quando a sessão existe, o portal reutiliza essa sessão. O botão **Ativar oferta** abre o detalhe oficial do par campanha/item, somente para ofertas cujo catálogo exige ativação. É o usuário que confirma a ação no site do Nordestão; abrir a página não é prova de ativação. Caso o portal redirecione ao login, volte ao NRD e abra a oferta novamente após entrar. O portal pode usar uma loja favorita diferente da selecionada no NRD; conferir titular, loja, elegibilidade, condições, data e confirmação na página oficial.

O navegador pode reusar a sessão de outra pessoa em aparelho compartilhado. Por isso a tela identifica que a sessão pertence ao navegador e instrui a conferir o titular e sair da conta no portal ao terminar. Nenhuma credencial, CPF, cookie ou token do consumidor é coletado nem sincronizado no NRD, no cache de ofertas ou no painel Mestre. Não há inferência de login ou estado de ativação a partir de um retorno do navegador. O acesso de reserva do servidor continua separado, sem ativações. O aplicativo não usa a conta de integração para ativar ofertas.

## Ativar tudo

Em 22/12/2026 a configuração pública oficial `GET https://idevercustomerportalapiprod.azurewebsites.net/api/Parameters/initial` retornou HTTP 200 com `enableActivateAllPromotions: false` para a origem `https://pravoce.nordestao.com.br`. A interface oficial possui suporte à ativação individual e em lote, mas só disponibiliza o lote segundo as preferências do operador. Não contornamos a configuração com uma sequência de chamadas individuais nem enviamos pedidos de ativação em nome de usuários. Se o Nordestão habilitar o recurso, a página oficial pode disponibilizar o próprio botão de ativação em lote sem um novo APK.

Referência: [portal de consumidor](https://pravoce.nordestao.com.br/), [Android Custom Tabs](https://developer.chrome.com/docs/android/custom-tabs), [política de privacidade do Nordestão](https://nordestao.com.br/politica-de-privacidade). As rotas de vitrine e detalhe foram verificadas na aplicação web pública do portal; não foram executadas chamadas de escrita, login de consumidor ou ativações reais durante o desenvolvimento.
