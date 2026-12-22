IPTV Player (Android TV) - leitor de listas M3U

1. Abre esta pasta no Android Studio (Hedgehog ou mais recente). Ele gera o Gradle wrapper e sincroniza sozinho.
2. Compila: Build > Build APK(s). O APK fica em app/build/outputs/apk/debug/.
3. Instala na TV por ADB (adb install app-debug.apk) ou com uma app de transferência de ficheiros.

Uso:
- Botão "Listas" (ou Menu no comando): escolher, adicionar (URL ou ficheiro) e trocar de lista. OK longo numa lista apaga-a.
- OK num canal: reproduz. OK longo: marca/desmarca favorito.
- Botões CH+/CH- (ou Page Up/Down): zapping. Menu: mudar de lista.
- "Ecrã inteiro" esconde a lista; Back volta a mostrá-la.

Compilar online (GitHub Actions):
1. Cria um repositório no github.com e carrega o conteúdo desta pasta (incluindo a pasta .github).
2. Separador Actions > "Build APK" > quando terminar, descarrega o artefacto "IPTVPlayer-apk".
