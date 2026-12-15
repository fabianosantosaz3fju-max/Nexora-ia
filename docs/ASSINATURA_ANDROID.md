# Assinatura do APK Android — ROBÔ 4 EM 1

O APK de depuração não é adequado para distribuição. O workflow `.github/workflows/android-release.yml` gera o APK de release quando os quatro GitHub Secrets de assinatura estiverem configurados.

## 1. Criar uma keystore própria

Faça isso em um computador confiável com Java 17 instalado. Escolha um local seguro fora da pasta do repositório:

```bash
keytool -genkeypair -v -keystore robo4em1-release.jks -alias robo4em1 -keyalg RSA -keysize 3072 -validity 10000
```

Guarde o arquivo `robo4em1-release.jks`, a senha do keystore, o alias e a senha da chave em um gerenciador de senhas e em backup offline seguro. A perda da chave pode impedir atualizações futuras instaláveis sobre a mesma versão. Não envie o arquivo nem as senhas por chat, e-mail ou commit.

## 2. Converter a keystore para Base64

Linux/macOS:

```bash
base64 -w 0 robo4em1-release.jks > robo4em1-release.jks.base64
```

macOS, caso `-w` não seja aceito:

```bash
base64 robo4em1-release.jks | tr -d '\\n' > robo4em1-release.jks.base64
```

PowerShell:

```powershell
[Convert]::ToBase64String([IO.File]::ReadAllBytes("robo4em1-release.jks")) | Set-Content -NoNewline robo4em1-release.jks.base64
```

O arquivo Base64 é tão sensível quanto a keystore original.

## 3. Cadastrar GitHub Secrets

No repositório, abra **Settings → Secrets and variables → Actions → New repository secret** e crie exatamente:

- `ANDROID_KEYSTORE_BASE64`: conteúdo completo do arquivo Base64.
- `ANDROID_KEYSTORE_PASSWORD`: senha do keystore.
- `ANDROID_KEY_ALIAS`: alias escolhido (exemplo: `robo4em1`).
- `ANDROID_KEY_PASSWORD`: senha da chave privada.

Nunca crie esses valores como GitHub Variables públicas. Não cole nenhum deles nesta conversa.

## 4. Gerar o APK assinado

Abra **Actions → Release assinado ROBÔ 4 EM 1 → Run workflow** na branch `main`. O workflow valida keystore, alias e senha da chave, compila, verifica a assinatura com `apksigner` e publica o APK e o SHA-256 como artefatos temporários.

Baixe o APK e o checksum diretamente da execução aprovada. Compare o SHA-256 local com o arquivo `.sha256` antes de instalar.

## 5. Antes de distribuir

- Instale o APK em aparelho físico e teste atualização sobre a versão anterior assinada.
- Guarde a keystore em pelo menos dois locais seguros e controlados.
- Confirme nome do responsável, política de privacidade, suporte e canais de contato.
- O workflow ainda não foi executado; só marcar release como concluído depois de uma execução bem-sucedida e teste real no aparelho.

## Limpeza

Depois de confirmar que o secret foi cadastrado, apague com segurança os arquivos temporários Base64 e qualquer cópia não necessária. Preserve a keystore original e os backups seguros.
