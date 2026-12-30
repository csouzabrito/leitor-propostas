# Leitor de Propostas

Lista as propostas comerciais em Word (.docx) cujo nome tem ITS + número e mostra horas do projeto, valor-hora, total e data.

## Usar
1. Extraia o zip em uma pasta e dê dois cliques em `iniciar.bat` (requer Java 8 ou superior).
2. O navegador abre em http://localhost:8090. Clique em **Escolher pasta**, entre na pasta das propostas e clique em **Usar esta pasta**.
3. Depois de listar, pesquise por número da proposta, RC ou valor-hora (dá para combinar os campos).
4. A pasta fica salva para a próxima vez. Para encerrar, feche a janela preta.

O sistema só lê os arquivos, não altera nada, e só atende o próprio computador.

## Estrutura
- `src/.../Main.java`: servidor HTTP e API
- `src/.../Varredura.java`: busca dos arquivos na pasta
- `src/.../LeitorDocx.java`: leitura do Word (parágrafos, tabelas, caixas de texto)
- `src/.../Extrator.java`: regras que localizam horas, valor-hora e data
- `web/index.html`: tela em Vue.js 3 (`web/vue.js` é a biblioteca, incluída para funcionar sem internet)

API: `GET /api/config`, `POST /api/propostas` (campos `diretorio` e `subpastas`) e `POST /api/pastas` (campo `diretorio`). Os POST exigem o cabeçalho `X-Leitor: 1`.

Depois de mudar o código, rode `compilar.bat` (requer JDK 9 ou superior).
Para trocar a porta, crie ou edite `config.properties` com `porta=8095`.
