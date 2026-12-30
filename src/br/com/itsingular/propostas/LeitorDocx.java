package br.com.itsingular.propostas;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;
import javax.xml.parsers.DocumentBuilderFactory;
import org.w3c.dom.Element;
import org.w3c.dom.Node;

/** Lê um .docx (que é um zip com XML dentro) e devolve parágrafos e tabelas. */
public class LeitorDocx {

    private static final String W = "http://schemas.openxmlformats.org/wordprocessingml/2006/main";
    private static final int LIMITE = 60 * 1024 * 1024;

    public static class Documento {
        /** Texto na ordem do documento; linhas de tabela viram "celula | celula". */
        public final List<String> linhas = new ArrayList<>();
        /** tabela -> linha -> célula (células mescladas ocupam as posições que cobrem) */
        public final List<List<List<String>>> tabelas = new ArrayList<>();
    }

    public static Documento ler(Path arquivo) throws Exception {
        Documento doc = new Documento();
        try (ZipFile zip = new ZipFile(arquivo.toFile())) {
            ZipEntry principal = zip.getEntry("word/document.xml");
            if (principal == null) throw new IOException("não parece ser um arquivo Word .docx válido");
            percorrer(raiz(zip, principal), doc);
            List<String> extras = new ArrayList<>();
            for (ZipEntry e : Collections.list(zip.entries())) {
                if (e.getName().matches("word/(header|footer)\\d*\\.xml")) extras.add(e.getName());
            }
            Collections.sort(extras);
            for (String nome : extras) percorrer(raiz(zip, zip.getEntry(nome)), doc);
        }
        return doc;
    }

    private static Element raiz(ZipFile zip, ZipEntry e) throws Exception {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        try (InputStream in = zip.getInputStream(e)) {
            byte[] b = new byte[8192];
            int n;
            while ((n = in.read(b)) > 0) {
                out.write(b, 0, n);
                if (out.size() > LIMITE) throw new IOException("documento grande demais");
            }
        }
        DocumentBuilderFactory f = DocumentBuilderFactory.newInstance();
        f.setNamespaceAware(true);
        f.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
        return f.newDocumentBuilder().parse(new ByteArrayInputStream(out.toByteArray())).getDocumentElement();
    }

    private static void percorrer(Node no, Documento doc) {
        for (Node f = no.getFirstChild(); f != null; f = f.getNextSibling()) {
            if (eh(f, "p")) {
                StringBuilder sb = new StringBuilder();
                List<Node> caixas = new ArrayList<>();
                texto(f, sb, caixas);
                adicionar(doc, sb.toString());
                for (Node c : caixas) percorrer(c, doc);   // caixas de texto (capa, carimbos)
            } else if (eh(f, "tbl")) {
                tabela(f, doc);
            } else if (!"Fallback".equals(f.getLocalName())) {
                percorrer(f, doc);
            }
        }
    }

    private static void tabela(Node tbl, Documento doc) {
        List<List<String>> linhas = new ArrayList<>();
        doc.tabelas.add(linhas);
        for (Node tr : filhos(tbl, "tr")) {
            List<String> celulas = new ArrayList<>();
            List<String> visiveis = new ArrayList<>();
            for (Node tc : filhos(tr, "tc")) {
                Documento interno = new Documento();
                percorrer(tc, interno);
                doc.tabelas.addAll(interno.tabelas);
                String t = String.join(" ", interno.linhas);
                int largura = 1;
                for (Node pr : filhos(tc, "tcPr"))
                    for (Node gs : filhos(pr, "gridSpan"))
                        try {
                            largura = Math.min(60, Integer.parseInt(((Element) gs).getAttributeNS(W, "val")));
                        } catch (NumberFormatException ignorado) { /* fica 1 */ }
                celulas.add(t);
                for (int i = 1; i < largura; i++) celulas.add("");
                if (!t.isEmpty()) visiveis.add(t);
            }
            linhas.add(celulas);
            adicionar(doc, String.join(" | ", visiveis));
        }
    }

    /** Filhos diretos com o nome dado, atravessando controles de conteúdo (sdt). */
    private static List<Node> filhos(Node pai, String nome) {
        List<Node> r = new ArrayList<>();
        for (Node f = pai.getFirstChild(); f != null; f = f.getNextSibling()) {
            if (eh(f, nome)) r.add(f);
            else if (eh(f, "sdt") || eh(f, "sdtContent") || eh(f, "ins")) r.addAll(filhos(f, nome));
        }
        return r;
    }

    private static void texto(Node no, StringBuilder sb, List<Node> caixas) {
        for (Node f = no.getFirstChild(); f != null; f = f.getNextSibling()) {
            if (eh(f, "t")) sb.append(f.getTextContent());
            else if (eh(f, "tab") || eh(f, "br") || eh(f, "cr")) sb.append(' ');
            else if (eh(f, "noBreakHyphen")) sb.append('-');
            else if (eh(f, "txbxContent")) caixas.add(f);
            else if (eh(f, "pPr") || eh(f, "rPr") || "Fallback".equals(f.getLocalName())) continue;
            else texto(f, sb, caixas);
        }
    }

    private static void adicionar(Documento doc, String s) {
        s = s.replaceAll("[\\s\\u00A0\\u202F\\u2007]+", " ").trim();
        if (!s.isEmpty()) doc.linhas.add(s);
    }

    private static boolean eh(Node n, String nome) {
        return nome.equals(n.getLocalName()) && W.equals(n.getNamespaceURI());
    }
}
