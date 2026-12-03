# Auditoria de integração Nossa Gente → NRDLOJAS-v2

**Data:** 2026-12-03  
**Artefato analisado:** APK fornecido localmente  
**SHA-256 do APK:** `0df53673cd7ab245358a0f192470d22a40fb3c8e260f9bbed6edd21b8b50a2f8`  
**Repositório comparado:** [bichocutela/NRDLOJAS-v2](https://github.com/bichocutela/NRDLOJAS-v2)

## Conclusão técnica

O APK é o aplicativo **Nossa Gente**, pacote Android `com.nossagente.nordestao`, versão `1.4.0`, build `22`, produzido com React Native/Expo e Hermes. A base de API incorporada é:

```text
https://app.nordestao.com.br/nossa-gente/v1
```

O contrato essencial já implementado no NRD está correto: login via `POST /auth/login`, JSON com as chaves `cpf` e `senha`, seguido de chamadas autenticadas com `Authorization: Bearer <token>`. Não há necessidade de trocar `matricula` por `cpf`; o APK oficial e o código atual do NRD concordam nesse ponto.

O APK não revelou uma chave privada de backend ou token de serviço estático. Ele expõe a URL pública da API e metadados Expo, como é normal em um cliente móvel. A senha de um usuário nunca deve ser colocada no código, em `BuildConfig`, em logs ou no repositório.

## Contrato de autenticação

### Login

```http
POST https://app.nordestao.com.br/nossa-gente/v1/auth/login
Accept: application/json
Content-Type: application/json; charset=utf-8
X-Requested-With: XMLHttpRequest
```

Payload confirmado no bundle e no NRD:

```json
{
  "cpf": "<11 dígitos>",
  "senha": "<senha>"
}
```

O APK normaliza o CPF para dígitos. O NRD faz a mesma validação e aceita o retorno em diferentes formatos, procurando `token`, `access_token`, `data.token` ou `user.token`. O token é o único valor de sessão que deve ser persistido, protegido por Android Keystore; a senha deve existir somente durante a requisição ou em um armazenamento local explicitamente opt-in e protegido.

### Consultas autenticadas

As requisições autenticadas usam:

```http
Accept: application/json
X-Requested-With: XMLHttpRequest
Cache-Control: no-cache, no-store
Pragma: no-cache
Authorization: Bearer <token>
```

O cliente do NRD acrescenta `_sync=<timestamp>` nas consultas genéricas para evitar cache indevido. Isso não muda o contrato funcional do endpoint.

## Endpoints identificados

A tabela separa chamadas que já estão implementadas no NRD de rotas que aparecem como literais no bundle do APK, mas que ainda não foram confirmadas como necessárias para o fluxo do NRD.

| Endpoint | Método | Situação | Uso provável |
|---|---:|---|---|
| `/auth/login` | POST | **Implementado e confirmado** | Autenticar colaborador com CPF e senha |
| `/me` | GET | **Implementado e confirmado** | Identidade autoritativa, nome, matrícula, id e dados do perfil |
| `/me/foto` | GET | **Implementado** | Foto autenticada; pode retornar imagem direta, JSON com referência ou ausência de foto |
| `/tempo-casa?limit=100&page=1` | GET | **Implementado** | Complementar admissão e tempo de empresa |
| `/ponto?limit=100` | GET | **Implementado** | Registros e resumo de ponto |
| `/promocoes?limit=10` | GET | **Implementado** | Promoções da conta autenticada |
| `/horas` | GET | **Implementado** | Banco de horas |
| `/convenios/compras/mercado/saldo` | GET | **Implementado** | Limite, gasto e saldo do convênio |
| `/convenios/compras/mercado/itens?limit=20` | GET | **Implementado** | Compras do convênio |
| `/colaboradores?limit=100&page=N` | GET | **Implementado no fluxo administrativo** | Localizar colaborador por matrícula para operações autorizadas |
| `/contatos?anon_0_abrirPonto` | GET/configuração | Observado no bundle | Área de contatos; o sufixo encontrado está concatenado com strings de UI e precisa de captura de tráfego para confirmação |
| `/enderecos` | GET/configuração | Observado no bundle | Endereços do colaborador |
| `/convenios` | GET/configuração | Observado no bundle | Área geral de convênios |
| `/compras/mercado/itens?limit=20` | GET/configuração | Observado no bundle | Caminho relativo usado na área de compras |
| `/noticias?limit=N` | GET | Observado no bundle | Notícias internas |
| `/ouvidoria` e `/ouvidoria/cliente` | GET/fluxo | Observado no bundle | Ouvidoria e histórico/área do cliente |
| `/ponto/atestados/cidsVisiveis` | GET | Observado no bundle | Dados auxiliares de atestados e CIDs |
| `/ponto/atestados/setores` | GET | Observado no bundle | Setores relacionados a atestados |
| `/rh/documentos?anon_0_aceitarPonto` | GET/configuração | Observado no bundle | Documentos de RH; o parâmetro visto está misturado a nomes de ações da interface |
| `/produtos/ruptura` | GET | Observado no bundle | Produtos/ruptura, aparentemente um módulo específico do app |
| `/ferias` | GET/fluxo | Observado no bundle | Área de férias; validar antes de integrar |
| `/auth/cadastro`, `/auth/senha/reset`, `/auth/senha/confirmar`, `/auth/reenviar-verificacao` | POST/fluxo | Observado no bundle | Cadastro, recuperação e verificação de conta; não são necessários para a integração de leitura do NRD |

As rotas observadas apenas como strings no bundle não devem ser tratadas como contrato confirmado. O bundle Hermes concatena strings de navegação e mensagens, portanto a confirmação correta exige observar o tráfego do app em aparelho autorizado ou consultar a implementação oficial correspondente.

## O que o NRD já faz corretamente

O arquivo [`NossaGenteApi.kt`](https://github.com/bichocutela/NRDLOJAS-v2/blob/main/app/src/main/java/com/example/data/NossaGenteApi.kt) já contém:

- base configurável por `NOSSA_GENTE_API_BASE_URL`, com fallback para a URL oficial;
- login por `cpf` e `senha`;
- recuperação de sessão expirada com credencial salva, limitada a uma nova tentativa;
- chamadas Bearer para `/me`, `/tempo-casa`, `/me/foto`, `/ponto`, `/promocoes`, `/horas`, saldo e itens do convênio;
- tratamento de `401` e `403` sem considerar a resposta como autorizada;
- parsing tolerante a envelopes `data`, `resultado`, `result`, `payload` e nomes alternativos de campos;
- limites para fotos e validação de conteúdo de imagem;
- sincronização de escala por Edge Functions, sem expor credenciais de serviço ao APK.

A implementação também mantém o token Nossa Gente separado do Firebase e do Supabase. Essa separação deve ser preservada.

## Integração com Supabase/NRD

Para a escala e a foto de escala, o NRD não deve chamar Firestore diretamente com credencial de serviço. O fluxo atual usa:

```text
POST <SUPABASE_URL>/functions/v1/save-my-days-off
POST <SUPABASE_URL>/functions/v1/upload-image
```

Headers necessários no cliente:

```http
Authorization: Bearer <SUPABASE_ANON_KEY>
apikey: <SUPABASE_ANON_KEY>
x-nossa-gente-token: <token retornado pelo login Nossa Gente>
```

Payloads relevantes:

```json
{ "action": "readMySchedules" }
```

```json
{ "year": 2026, "month": 12, "daysOff": [5, 12, 19] }
```

Para foto de escala, o upload é multipart com `path=work-schedule-photos/<matrícula>/<AAAA-MM>.jpg` e `file`, seguido de `saveRosterPhoto` com a URL pública retornada. O servidor confirma a identidade pelo `/me` antes de ler ou gravar a escala.

## Segurança e credenciais

A credencial de teste fornecida para a análise não foi escrita neste relatório, no repositório, em arquivo de configuração, log ou artefato de saída. Também não foram armazenados token, cookie ou corpo de resposta pessoal.

O APK contém a URL pública da API e o identificador Expo, mas não foi encontrado um segredo de serviço estático na configuração principal nem no bundle. Ainda assim, qualquer segredo incorporado em um APK pode ser extraído. Portanto:

1. não incorporar senha Nossa Gente, senha ACP, `service_role`, conta de serviço Firebase ou token administrativo no APK;
2. manter somente chaves públicas necessárias ao cliente, com autorização aplicada no servidor;
3. não registrar headers `Authorization`, `x-nossa-gente-token`, cookies ou corpos pessoais;
4. usar somente GETs para a fase de descoberta de novos endpoints;
5. invalidar a credencial de teste se ela for de produção ou compartilhada com outros ambientes.

## Validação online

Foi tentada uma validação somente leitura com login e consultas subsequentes a `/me`, `/promocoes`, `/ponto` e `/tempo-casa`, sem imprimir credenciais, token ou dados pessoais. O ambiente de execução falhou antes de receber uma resposta HTTP, com `SSL_ERROR_SYSCALL`/`UNEXPECTED_EOF_WHILE_READING` ao conectar em `app.nordestao.com.br:443`.

Isso não contradiz o contrato estático nem prova indisponibilidade da API. A validação final deve ser feita no aparelho Android ou em um ambiente com TLS funcional, registrando apenas status HTTP, duração, tamanho e formato sanitizado da resposta.

## Próximos passos recomendados

1. Manter a base atual em `NOSSA_GENTE_API_BASE_URL` e não alterar o payload de login.
2. Compilar o NRD com a mesma base e testar em aparelho com um usuário autorizado.
3. Validar primeiro `/auth/login`, `/me`, `/promocoes?limit=10` e `/ponto?limit=100`.
4. Validar depois `/horas`, saldo/itens do convênio e `/me/foto`.
5. Conferir se o token de sessão expira e se a recuperação limitada funciona sem loop.
6. Testar escala somente pelas Edge Functions, incluindo conflito de revisão e identidade/matrícula divergente.
7. Só integrar as rotas observadas no bundle que ainda não estão no NRD depois de capturar método, parâmetros e JSON sanitizado em um fluxo autorizado.

**Resultado:** para o objetivo atual do NRD — login Nossa Gente, promoções, ponto, perfil, banco de horas, convênio e escala — a implementação existente está alinhada ao APK analisado. O trabalho restante é validação no dispositivo e, se desejado, expansão controlada para módulos secundários como notícias, documentos, ouvidoria e férias.

## Referências

[1]: https://github.com/bichocutela/NRDLOJAS-v2 "Repositório NRDLOJAS-v2"

[2]: https://github.com/bichocutela/NRDLOJAS-v2/blob/main/app/src/main/java/com/example/data/NossaGenteApi.kt "Cliente Nossa Gente do NRDLOJAS-v2"

[3]: https://github.com/bichocutela/NRDLOJAS-v2/blob/main/AUTH_CONTRACT_REVIEW.md "Revisão do contrato de autenticação"

[4]: https://app.nordestao.com.br/nossa-gente/v1 "Base pública configurada no APK Nossa Gente"
