# Santa Prompter — teleprompter para Android

App nativo (Android 8.0 ou mais novo), sem dependências externas.

## Como gerar o APK

### Opção A — GitHub (grátis, só pelo navegador)
1. Crie uma conta em github.com (se ainda não tiver) e clique em **New repository**. Dê um nome (ex.: `salazar-prompter`) e crie.
2. Na página do repositório, clique em **uploading an existing file** e arraste **todo o conteúdo** da pasta `SantaPrompter` (as pastas `app`, `gradle`, `.github` e os arquivos soltos). Clique em **Commit changes**.
   - Se a pasta `.github` não subir (alguns navegadores escondem pastas que começam com ponto): vá em **Actions › set up a workflow yourself**, apague o conteúdo e cole o texto do arquivo `.github/workflows/build-apk.yml`. Salve.
3. Abra a aba **Actions**. A tarefa "Gerar APK" roda sozinha (uns 3–5 minutos).
4. Quando ficar verde, clique nela e baixe **SantaPrompter-apk** em *Artifacts*. Dentro do .zip está o `app-release.apk`.
5. Mande o APK para o celular, abra e permita "instalar apps desconhecidos".

### Opção B — Android Studio
Abra a pasta `SantaPrompter` no Android Studio, espere sincronizar e use **Build › Build APK(s)**.

## Como usar

- **Roteiros**: crie, cole, importe .txt ou compartilhe um texto de qualquer app (WhatsApp, Docs, Notas) para o Santa Prompter.
- **Tela do prompter**: toque para mostrar/esconder os controles. Arraste o texto com o dedo para posicionar.
- **Ajustes** (⚙): fonte, negrito, tamanho, espaçamento, margens, centralizar, cores, apagar texto já lido,
  velocidade em palavras/minuto **ou** duração total do vídeo, contagem regressiva, espelhamento horizontal/vertical,
  guia de olhar (setas + faixa) e a posição dela na tela.
- **Modo voz** (🎙): o texto avança conforme você lê em voz alta. Usa o reconhecimento de voz do Google
  (para funcionar sem internet: Configurações › Google › Reconhecimento de voz offline › baixar Português).
  Funciona melhor quando o celular do prompter não é o mesmo que está gravando.

## Controle externo

**Controle Bluetooth** (passador de slides, botão de selfie, teclado, controle de mídia):
| Botão | Ação |
|---|---|
| ▶ / ◀ , PageDown / PageUp, ↓ / ↑ | avança / volta um trecho |
| Espaço, Enter, ▶❚❚ de mídia | play / pausa |
| Segurar avançar / voltar | próximo / roteiro anterior |
| Segurar play | volta ao início |
| Vol+ / Vol− (botão de selfie) | volta / avança, ou play/pausa (escolha nos ajustes) |
| N / P, 1–9 | troca de roteiro |
| + / − | velocidade |
| V, M, H | voz, espelho, início |

**Outro celular como controle (Wi-Fi)**: os dois aparelhos na mesma rede (ou o controle conectado no roteador/ponto
de acesso do celular do prompter). Abra no navegador o endereço mostrado na barra de cima do prompter
(ex.: `http://192.168.0.15:8080/4821`). Pelo controle dá para dar play/pausa, voltar, avançar, mudar velocidade e fonte,
trocar de roteiro e até enviar um texto novo direto para o prompter.
