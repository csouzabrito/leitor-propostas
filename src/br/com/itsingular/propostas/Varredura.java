package br.com.itsingular.propostas;

import java.io.IOException;
import java.nio.file.*;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/** Percorre o diretório e lê os arquivos Word cujo nome traz ITS + número. */
public class Varredura {

    private static final Pattern ITS = Pattern.compile("(?<![A-Za-z])ITS[\\s_.-]*(\\d{1,8})", Pattern.CASE_INSENSITIVE);

    public static Map<String, Object> executar(Path dir, boolean subpastas) throws IOException {
        final List<Path> arquivos = new ArrayList<>();
        final List<String> ignorados = new ArrayList<>();
        final List<String> semAcesso = new ArrayList<>();
        Files.walkFileTree(dir, EnumSet.noneOf(FileVisitOption.class), subpastas ? 30 : 1, new SimpleFileVisitor<Path>() {
            @Override public FileVisitResult visitFile(Path f, BasicFileAttributes a) {
                String nome = f.getFileName().toString();
                String n = nome.toLowerCase(Locale.ROOT);
                boolean word = n.endsWith(".docx") || n.endsWith(".docm") || n.endsWith(".doc");
                if (a.isDirectory() || !word || nome.startsWith("~$")) return FileVisitResult.CONTINUE;
                if (ITS.matcher(nome).find()) arquivos.add(f); else ignorados.add(nome);
                return FileVisitResult.CONTINUE;
            }
            @Override public FileVisitResult visitFileFailed(Path f, IOException e) {
                semAcesso.add(f.toString());
                return FileVisitResult.CONTINUE;
            }
        });
        List<Proposta> lidas = arquivos.parallelStream().map(f -> ler(dir, f)).collect(Collectors.toList());
        List<Map<String, Object>> lista = lidas.stream().filter(Varredura::comercial)
                .sorted(Comparator.comparingInt((Proposta p) -> p.its).reversed().thenComparing(p -> p.arquivo))
                .map(Proposta::paraMapa).collect(Collectors.toList());
        Map<String, Object> r = new LinkedHashMap<>();
        r.put("diretorio", dir.toString());
        r.put("propostas", lista);
        r.put("tecnicas", (int) lidas.stream().filter(p -> p.tipo.equals("Técnica")).count());
        r.put("semTipo", lidas.stream().filter(p -> !comercial(p) && !p.tipo.equals("Técnica"))
                .map(p -> p.arquivo).sorted().collect(Collectors.toList()));
        r.put("ignorados", ignorados);
        r.put("semAcesso", semAcesso);
        return r;
    }

    /** Entram as comerciais e também as que não puderam ser lidas, para não sumirem sem aviso. */
    private static boolean comercial(Proposta p) {
        return p.tipo.toLowerCase(Locale.ROOT).contains("comercial") || (p.tipo.isEmpty() && p.erro != null);
    }

    static Proposta ler(Path base, Path f) {
        Proposta p = new Proposta();
        p.arquivo = f.getFileName().toString();
        Path rel = base.relativize(f).getParent();
        p.pasta = rel == null ? "" : rel.toString();
        Matcher m = ITS.matcher(p.arquivo);
        if (m.find()) p.its = Integer.parseInt(m.group(1));
        p.tipo = Extrator.tipo(p.arquivo.matches("(?i)^its.*") ? p.arquivo : "ITS " + p.arquivo);
        Extrator.lerRc(p.arquivo, p);
        if (p.tipo.equals("Técnica")) return p;            // não entra na lista, nem precisa abrir
        boolean tipoNoNome = !p.tipo.isEmpty();
        if (p.arquivo.toLowerCase(Locale.ROOT).endsWith(".doc")) {
            p.erro = "Formato antigo (.doc). Abra no Word e salve como .docx para que seja lido.";
            return p;
        }
        try {
            Extrator.extrair(LeitorDocx.ler(f), p);
            if (!tipoNoNome && p.valorHora != null) p.tipo = "Comercial";   // só a comercial traz valor-hora
        } catch (Exception e) {
            p.erro = "Não foi possível ler: o arquivo pode estar corrompido, protegido por senha ou sem permissão.";
            System.err.println("Falha em " + f + ": " + e);
        }
        return p;
    }
}
