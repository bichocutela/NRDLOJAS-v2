# Banner padrão do NRD

Este fluxo altera só `config/appSettings.bannerUrl`. Não publica APK, não grava arquivos no Supabase e não altera a agenda por tema. Anexar artes PNG, WebP ou JPG à pasta `assets/` deste diretório em `main` usando upload binário, não salvar bytes como texto. Tamanho máximo de 5 MiB e 12 megapixels, um quadro. Os arquivos e seus links são públicos: use apenas artes destinadas ao catálogo público.

1. Em **Actions → Publicar banner padrão do NRD → Run workflow**, manter a branch `main`, escolher **validar** e preencher o caminho. O teste é público e não autentica no Firebase. Abra a URL exibida e confira a arte.
2. Para uma publicação autorizada, rodar novamente com **publicar**, o mesmo caminho e o SHA-256 obtido na validação. Só o campo do banner padrão é alterado; o fluxo cancela se o documento mudar entre a leitura e a escrita. Não substituir registros de temas ou mexer no conteúdo ativo em caso de erro.

## Configuração de uma vez

- Criar conta dedicada em Firebase Authentication no projeto NRD. Não usar Mestre/Admin, papéis administrativos ou uma senha já utilizada. Atribuir à conta a autorização personalizada booleana `nrd_banner_publisher: true` por Firebase Admin SDK em ambiente administrativo confiável. Confirmar UID e projeto antes de atribuir a autorização; nunca guardar credenciais administrativas no workflow.
- Publicar as regras revisadas só depois de testar em ambiente de teste. Verificar que a conta dedicada pode atualizar somente `bannerUrl` com imagem do caminho permitido, não pode alterar campos da agenda, escrever outros documentos, criar ou excluir o documento. Confirmar que Mestre, Admin e leitura pública mantêm o comportamento atual.
- Salvar os valores da conta dedicada em **Settings → Secrets and variables → Actions**: `FIREBASE_BANNER_EMAIL`, `FIREBASE_BANNER_PASSWORD`, `FIREBASE_BANNER_API_KEY` (chave cliente do projeto para Firebase Auth, não uma chave de conta de serviço). Não enviar valores no chat ou em commits.
- A arte antiga embutida pode falhar na validação; não recodificar bytes corrompidos. Use uma fonte íntegra. Antes do primeiro uso real, testar em staging e escolher a arte que substituirá o banner padrão.
