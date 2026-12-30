# Assinatura do APK

Android só deixa instalar uma versão nova **por cima** da antiga (mantendo os dados) se as duas
tiverem a mesma assinatura. Para isso valer em qualquer build do GitHub Actions, a chave de
assinatura precisa ser sempre a mesma.

## Padrão: `stigler-debug.p12` (versionado aqui, sem secret)

- Keystore criado só para este app. Senha `android`, alias `stigler`.
- SHA-256 do certificado em `debug-sha256.txt`; o workflow falha se o APK sair com outra assinatura.
- **É público**, como o repositório: qualquer pessoa consegue assinar um APK com ele. O risco
  prático é alguém te convencer a instalar um APK adulterado de outra origem, que passaria por
  atualização do Stigler. Instale só os APKs baixados do Actions deste repositório.

## Opcional: keystore privado via secrets

Se os dois secrets abaixo existirem no repositório, o workflow assina com eles no lugar:

| Secret | Conteúdo |
| --- | --- |
| `STIGLER_KEYSTORE_BASE64` | arquivo `.p12` (PKCS12, alias `stigler`) em base64 |
| `STIGLER_KEYSTORE_PASSWORD` | senha do keystore (a mesma da chave) |

Trocar de chave muda a assinatura: o app instalado precisa ser **desinstalado uma vez** (os dados
locais se perdem; a partir da Fase 2, exporte o backup antes). Depois disso, perder o keystore
privado ou os secrets tem o mesmo efeito. Guarde uma cópia fora do GitHub.

Nunca versione um keystore privado: o `.gitignore` bloqueia `*.jks`, `*.keystore` e `*.p12`
(exceto o de debug acima).
