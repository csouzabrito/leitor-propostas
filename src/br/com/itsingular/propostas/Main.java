package br.com.itsingular.propostas;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import java.awt.Desktop;
import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.Executors;

/** Servidor local: entrega a tela e a API. Atende somente este computador (127.0.0.1). */
public class Main {

    private static final Path CONFIG = Paths.get("config.properties");
    private static final Properties cfg = new Properties();

    public static void main(String[] args) throws Exception {
        if (Files.exists(CONFIG)) try (Reader r = Files.newBufferedReader(CONFIG, StandardCharsets.UTF_8)) { cfg.load(r); }
        int porta = Integer.parseInt(cfg.getProperty("porta", "8090").trim());
        HttpServer s = null;
        for (int i = 0; s == null; i++) {
            try {
                s = HttpServer.create(new InetSocketAddress(InetAddress.getByName("127.0.0.1"), porta + i), 0);
            } catch (BindException e) {
                if (i == 20) throw e;
            }
        }
        s.createContext("/", Main::atender);
        s.setExecutor(Executors.newFixedThreadPool(4));
        s.start();
        String url = "http://localhost:" + s.getAddress().getPort();
        System.out.println("\n  Leitor de Propostas no ar: " + url + "\n  Para encerrar, feche esta janela.\n");
        if (!Arrays.asList(args).contains("--sem-navegador")) {
            try { Desktop.getDesktop().browse(new URI(url)); }
            catch (Throwable e) { System.out.println("  Abra o endereço acima no navegador."); }
        }
    }

    private static void atender(HttpExchange x) throws IOException {
        try {
            String host = String.valueOf(x.getRequestHeaders().getFirst("Host"));
            if (!host.matches("(localhost|127\\.0\\.0\\.1)(:\\d+)?")) { json(x, 403, erro("Acesso negado.")); return; }
            String rota = x.getRequestURI().getPath();
            if (rota.equals("/api/config")) {
                Map<String, Object> m = new LinkedHashMap<>();
                m.put("diretorio", cfg.getProperty("diretorio", ""));
                m.put("subpastas", !"false".equals(cfg.getProperty("subpastas")));
                json(x, 200, m);
            } else if (rota.equals("/api/propostas") || rota.equals("/api/pastas")) {
                // o cabeçalho próprio impede que outros sites acionem a leitura pelo navegador
                if (!"POST".equals(x.getRequestMethod()) || x.getRequestHeaders().getFirst("X-Leitor") == null)
                    json(x, 405, erro("Requisição inválida."));
                else if (rota.equals("/api/pastas")) pastas(x);
                else propostas(x);
            } else arquivo(x, rota.equals("/") ? "/index.html" : rota);
        } catch (Exception e) {
            e.printStackTrace();
            json(x, 500, erro("Erro inesperado: " + e.getMessage()));
        } finally {
            x.close();
        }
    }

    /** Lista as subpastas de uma pasta; sem pasta informada, os atalhos e unidades do computador. */
    private static void pastas(HttpExchange x) throws IOException {
        String dir = formulario(x).getOrDefault("diretorio", "").trim().replaceAll("^\"|\"$", "");
        List<Object> itens = new ArrayList<>();
        Map<String, Object> r = new LinkedHashMap<>();
        Path p = null;
        try { if (!dir.isEmpty()) p = Paths.get(dir); } catch (InvalidPathException ignorado) { /* volta ao início */ }
        if (p == null || !p.isAbsolute() || !Files.isDirectory(p)) {
            Path casa = Paths.get(System.getProperty("user.home"));
            atalho(itens, "Área de Trabalho", casa.resolve("Desktop"));
            atalho(itens, "Documentos", casa.resolve("Documents"));
            atalho(itens, "Downloads", casa.resolve("Downloads"));
            try (DirectoryStream<Path> ds = Files.newDirectoryStream(casa, "OneDrive*")) {
                for (Path o : ds) atalho(itens, o.getFileName().toString(), o);
            } catch (IOException ignorado) { /* sem OneDrive */ }
            atalho(itens, "Minha pasta de usuário", casa);
            for (File u : File.listRoots()) atalho(itens, "Disco " + u.getPath(), u.toPath());
            r.put("atual", "");
            r.put("acima", null);
        } else {
            p = p.normalize();
            List<Path> subs = new ArrayList<>();
            try (DirectoryStream<Path> ds = Files.newDirectoryStream(p)) {
                for (Path f : ds) {
                    String n = f.getFileName().toString();
                    try {
                        if (Files.isDirectory(f) && !n.startsWith(".") && !n.startsWith("$") && !Files.isHidden(f)) subs.add(f);
                    } catch (IOException ignorado) { /* pasta sem acesso */ }
                }
            } catch (IOException | DirectoryIteratorException e) {
                json(x, 400, erro("Sem permissão para abrir esta pasta."));
                return;
            }
            subs.sort(Comparator.comparing(f -> f.getFileName().toString(), java.text.Collator.getInstance(new Locale("pt", "BR"))));
            for (Path f : subs) atalho(itens, f.getFileName().toString(), f);
            r.put("atual", p.toString());
            r.put("acima", p.getParent() == null ? "" : p.getParent().toString());
        }
        r.put("pastas", itens);
        json(x, 200, r);
    }

    private static void atalho(List<Object> itens, String nome, Path p) {
        if (!Files.isDirectory(p)) return;
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("nome", nome);
        m.put("caminho", p.toString());
        itens.add(m);
    }

    private static Map<String, String> formulario(HttpExchange x) throws IOException {
        Map<String, String> f = new HashMap<>();
        for (String par : new String(tudo(x.getRequestBody()), StandardCharsets.UTF_8).split("&")) {
            String[] kv = par.split("=", 2);
            if (kv.length == 2) f.put(kv[0], URLDecoder.decode(kv[1], "UTF-8"));
        }
        return f;
    }

    private static void propostas(HttpExchange x) throws IOException {
        Map<String, String> f = formulario(x);
        // "Copiar como caminho" do Windows põe aspas em volta
        String dir = f.getOrDefault("diretorio", "").trim().replaceAll("^\"|\"$", "");
        boolean sub = !"false".equals(f.get("subpastas"));
        Path p;
        try { p = Paths.get(dir); } catch (InvalidPathException e) { p = null; }
        if (dir.isEmpty()) { json(x, 400, erro("Informe a pasta das propostas.")); return; }
        if (p == null || !p.isAbsolute() || !Files.isDirectory(p)) {
            json(x, 400, erro("Pasta não encontrada: " + dir + ". Use o caminho completo, como C:\\Propostas."));
            return;
        }
        Map<String, Object> r = Varredura.executar(p, sub);
        synchronized (cfg) {
            cfg.setProperty("diretorio", dir);
            cfg.setProperty("subpastas", String.valueOf(sub));
            try (Writer w = Files.newBufferedWriter(CONFIG, StandardCharsets.UTF_8)) { cfg.store(w, "Leitor de Propostas"); }
            catch (IOException e) { System.err.println("Não foi possível salvar a configuração: " + e); }
        }
        json(x, 200, r);
    }

    private static void arquivo(HttpExchange x, String rota) throws IOException {
        String tipo = rota.equals("/index.html") ? "text/html" : rota.equals("/vue.js") ? "text/javascript" : null;
        try (InputStream in = tipo == null ? null : abrirWeb(rota)) {
            if (in == null) enviar(x, 404, "text/plain", "Não encontrado".getBytes(StandardCharsets.UTF_8));
            else enviar(x, 200, tipo, tudo(in));
        }
    }

    /** Dentro do .jar a tela vem empacotada; rodando pela IDE, vem da pasta web do projeto. */
    private static InputStream abrirWeb(String rota) throws IOException {
        InputStream in = Main.class.getResourceAsStream("/web" + rota);
        Path local = Paths.get("web" + rota);
        return in == null && Files.exists(local) ? Files.newInputStream(local) : in;
    }

    private static Map<String, Object> erro(String msg) { return Collections.<String, Object>singletonMap("erro", msg); }

    private static void json(HttpExchange x, int status, Object o) throws IOException {
        enviar(x, status, "application/json", Json.de(o).getBytes(StandardCharsets.UTF_8));
    }

    private static void enviar(HttpExchange x, int status, String tipo, byte[] b) throws IOException {
        x.getResponseHeaders().set("Content-Type", tipo + "; charset=utf-8");
        x.getResponseHeaders().set("Cache-Control", "no-store");
        x.sendResponseHeaders(status, b.length);
        x.getResponseBody().write(b);
    }

    private static byte[] tudo(InputStream in) throws IOException {
        ByteArrayOutputStream o = new ByteArrayOutputStream();
        byte[] b = new byte[8192];
        int n;
        while ((n = in.read(b)) > 0) o.write(b, 0, n);
        return o.toByteArray();
    }
}
