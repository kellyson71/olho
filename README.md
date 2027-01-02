# Olho

Aplicativo Android muito leve (cerca de 145 KB) que abre direto na câmera de casa. Feito para câmeras Yoosee e parecidas, com RTSP em H.265 por UDP.

- Mostra na hora a última imagem e troca pelo vídeo ao vivo.
- HD, som, zoom com dois dedos ou toque duplo e reconexão automática, com a última imagem na tela enquanto o vídeo volta.
- Move a câmera (ONVIF, porta 5000): um toque anda um passo, segurar continua.
- Encontra a câmera de novo se o roteador trocar o endereço dela.
- Atualização pelas releases deste repositório.

## Usar

Ative o RTSP no aplicativo da câmera e defina uma senha. Baixe o `Olho.apk` em [Releases](../../releases/latest) e informe endereço, usuário e senha. Os dados ficam cifrados no celular.

As gravações do cartão não aparecem aqui: a câmera testada não as oferece por RTSP nem por ONVIF.

## Compilar

JDK 21 e Android SDK: `./gradlew assembleRelease`. Para uma versão já configurada, crie `camera.properties` (fora do git) com `usuario`, `senha` e `ip`. Esse APK contém a senha: não compartilhe. Testes: `./testar.sh`.

Efeitos adaptados do React Bits: `LICENCA-REACTBITS.md`.
