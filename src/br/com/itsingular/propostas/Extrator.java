package br.com.itsingular.propostas;

import java.math.BigDecimal;
import java.text.Normalizer;
import java.time.DateTimeException;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Regras que localizam horas, valor-hora e data no texto da proposta.
 * Se o modelo da proposta mudar, os padrões a ajustar são os deste arquivo.
 */
public class Extrator {

    private static final String NUM = "(\\d{1,3}(?:\\.\\d{3})+(?:,\\d+)?|\\d+(?:[.,]\\d+)?)";

    // ---- rótulos (comparados sem acento e em minúsculas) ----
    private static final String VALOR_HORA =
            "(?:(?:valor|preco|vlr?\\.?|custo|taxa|tarifa)\\s*(?:unitario)?\\s*(?:por|da|de|/|-)?\\s*(?:hora|h)\\b|r\\$\\s*/\\s*h(?:ora)?\\b|hora\\s*\\(\\s*r\\$\\s*\\))";
    private static final Pattern ROTULO_VALOR_HORA = Pattern.compile(VALOR_HORA);
    private static final Pattern ROTULO_HORAS = Pattern.compile("\\b(horas?|hrs?|hs)\\b|carga horaria");
    private static final Pattern NAO_E_HORAS = Pattern.compile(
            "valor|preco|r\\$|custo|taxa|tarifa|vlr?\\b|\\bdia|diari|seman|extra|atendimento|resposta|horario");
    private static final Pattern ROTULO_TOTAL = Pattern.compile("(valor|preco|investimento|custo)\\s*(\\w+\\s*)?(total|global)|total\\s*(\\(?r\\$|geral)");

    // ---- frases no texto corrido ----
    private static final Pattern FRASE_VALOR_HORA = Pattern.compile(
            VALOR_HORA + "(?:[^\\d|]{0,60}?r\\$\\s*|\\s*[:=]\\s*)" + NUM);
    private static final Pattern FRASE_VALOR_POR_HORA = Pattern.compile(
            "r\\$\\s*" + NUM + "\\s*(?:\\([^)]*\\)\\s*)?(?:/\\s*|por\\s+|a\\s+|cada\\s+)h(?:ora)?\\b");
    private static final Pattern FRASE_HORAS_ROTULO = Pattern.compile(
            "(?:total|quantidade|qtde?\\.?|numero|estimativa|volume|carga)\\s*(?:estimad[ao]\\s*)?(?:de\\s*)?(?:horas?|horaria)[^\\d|]{0,50}?" + NUM);
    private static final Pattern FRASE_HORAS = Pattern.compile(
            "(?<![\\d.,/:])" + NUM + "(?:\\s*(?:\\([^)]*\\)\\s*)?(?:horas?|hrs?|hs)|(?<=\\d{3})\\s?h)\\b");   // "200h" sim, "18h" (horário) não
    private static final Pattern HORAS_DEPOIS_RUIM = Pattern.compile(
            "^\\s*(?:uteis\\s*)?(?:/|por\\s+|ao\\s+|a cada|diari|seman|mensa|uteis|corrid|de antecedencia|apos|x\\s*7|por dia|extra)");
    private static final Pattern HORAS_ANTES_RUIM = Pattern.compile(
            "(?:ate|prazo de|prazo maximo de|minimo de|antecedencia de|dentro de|apos|cada|r\\$)\\s*$");

    // ---- RC: "ODPV_RC00013881", "RC: 13881", "RC nº 00013881" ----
    private static final Pattern RC = Pattern.compile("(?<![a-z])rc[\\s_.:#|-]*(?:(?:n[o.º°]*|numero)[\\s.:]*)?(\\d{4,12})(?!\\d)");

    // ---- datas ----
    private static final List<String> MESES = Arrays.asList("janeiro", "fevereiro", "marco", "abril", "maio", "junho",
            "julho", "agosto", "setembro", "outubro", "novembro", "dezembro");
    private static final Pattern DATA_EXTENSO = Pattern.compile(
            "\\b(\\d{1,2})\\s*[ºo°ª]?\\s*(?:de\\s+)?(" + String.join("|", MESES) + ")\\s*(?:de\\s+|/)?(\\d{4})\\b");
    private static final Pattern DATA_NUMERICA = Pattern.compile("(?<![\\d/.-])(\\d{1,2})[/.-](\\d{1,2})[/.-](\\d{4}|\\d{2})(?![\\d/-])");
    private static final Pattern DATA_RUIM = Pattern.compile(
            "valid|vigenc|inicio|termino|\\bfim\\b|entrega|previs|\\blei\\b|decreto|fundad|desde|rfp|revis|nascim|vencim|\\bate\\b");

    private static class Achado<T> {
        final T valor; final int peso; final String trecho;
        Achado(T valor, int peso, String trecho) { this.valor = valor; this.peso = peso; this.trecho = trecho; }
    }

    public static void extrair(LeitorDocx.Documento doc, Proposta p) {
        List<Achado<BigDecimal>> horas = new ArrayList<>();
        List<Achado<BigDecimal>> valores = new ArrayList<>();
        List<Achado<BigDecimal>> totais = new ArrayList<>();
        for (List<List<String>> t : doc.tabelas) {
            lerTabela(t, ROTULO_VALOR_HORA, null, valores, true);
            lerTabela(t, ROTULO_HORAS, NAO_E_HORAS, horas, false);
            lerTabela(t, ROTULO_TOTAL, null, totais, true);
        }
        List<Achado<LocalDate>> datas = new ArrayList<>();
        for (String linha : doc.linhas) {
            String n = normalizar(linha);
            if (p.rc == null) lerRc(linha, p);
            Matcher m = FRASE_VALOR_HORA.matcher(n);
            while (m.find()) somar(valores, m.group(1), 2, linha, m.start());
            m = FRASE_VALOR_POR_HORA.matcher(n);
            while (m.find()) somar(valores, m.group(1), 2, linha, m.start());
            m = FRASE_HORAS_ROTULO.matcher(n);
            while (m.find()) {
                String depois = n.substring(m.end()).replaceFirst("^\\s*(\\([^)]*\\)\\s*)?(horas?|hrs?|hs|h)\\b", "");
                if (!n.substring(m.start(), m.start(1)).contains("r$") && !HORAS_DEPOIS_RUIM.matcher(depois).find())
                    somar(horas, m.group(1), 2, linha, m.start());
            }
            m = FRASE_HORAS.matcher(n);
            while (m.find()) {
                if (HORAS_DEPOIS_RUIM.matcher(n.substring(m.end())).find()) continue;
                if (HORAS_ANTES_RUIM.matcher(n.substring(0, m.start())).find()) continue;
                somar(horas, m.group(1), 1, linha, m.start());
            }
            lerDatas(linha, n, datas);
        }

        Achado<BigDecimal> h = melhor(horas), v = melhor(valores), t = melhor(totais);
        Achado<LocalDate> d = melhor(datas);
        if (h != null) { p.horas = h.valor; p.trechos.put("horas", h.trecho); }
        if (v != null) { p.valorHora = v.valor; p.trechos.put("valorHora", v.trecho); }
        if (t != null) p.valorTotalInformado = t.valor;
        if (d != null) { p.data = d.valor; p.trechos.put("data", d.trecho); }

        if (ambiguo(horas, h)) p.avisos.add("Há mais de uma quantidade de horas no documento; foi usada a primeira.");
        if (ambiguo(valores, v)) p.avisos.add("Há mais de um valor-hora no documento; foi usado o primeiro.");
        BigDecimal total = p.total();
        if (total != null && t != null && total.subtract(t.valor).abs().compareTo(BigDecimal.ONE) > 0)
            p.avisos.add("Horas x valor-hora não bate com o valor total escrito no documento (R$ "
                    + String.format(java.util.Locale.forLanguageTag("pt-BR"), "%,.2f", t.valor) + ").");

        if (p.tipo.isEmpty()) {
            for (String linha : doc.linhas) {
                p.tipo = tipo(linha);
                if (!p.tipo.isEmpty()) break;
            }
        }
    }

    /** Guarda a primeira RC encontrada no texto (nome do arquivo ou linha do documento). */
    static void lerRc(String s, Proposta p) {
        Matcher m = RC.matcher(normalizar(s));
        if (!m.find()) return;
        p.rc = "RC" + m.group(1);
        p.trechos.put("rc", recorte(s, m.start()));
    }

    /** "Proposta Comercial" / "Proposta Técnica" num título ou nome de arquivo. */
    public static String tipo(String s) {
        String n = normalizar(s).replace('_', ' ').replace('-', ' ');
        boolean c = n.contains("comercial"), t = n.matches(".*\\btecnic[ao]\\b.*");
        if (!n.contains("proposta") && !n.matches("^its.*")) return "";
        return c && t ? "Técnica e comercial" : c ? "Comercial" : t ? "Técnica" : "";
    }

    /** Procura o rótulo como cabeçalho de coluna (valor abaixo) ou de linha (valor à direita). */
    private static void lerTabela(List<List<String>> tab, Pattern rotulo, Pattern excluir,
                                  List<Achado<BigDecimal>> out, boolean dinheiro) {
        for (int i = 0; i < tab.size(); i++) {
            List<String> linha = tab.get(i);
            for (int c = 0; c < linha.size(); c++) {
                String r = normalizar(linha.get(c));
                if (r.isEmpty() || r.length() > 60 || !rotulo.matcher(r).find()) continue;
                if (excluir != null && excluir.matcher(r).find()) continue;
                if (!dinheiro && r.matches("^" + NUM + ".*")) continue;      // já é o valor, não o rótulo
                int dir = c + 1;
                while (dir < linha.size() && linha.get(dir).isEmpty()) dir++;
                BigDecimal v = dir < linha.size() ? celula(linha.get(dir), dinheiro) : null;
                if (v != null) {
                    out.add(new Achado<>(v, 3, linha.get(c) + ": " + linha.get(dir)));
                    continue;
                }
                for (int j = i + 1; j < tab.size(); j++) {
                    List<String> abaixo = tab.get(j);
                    if (!abaixo.isEmpty() && normalizar(abaixo.get(0)).startsWith("total")) break;
                    v = c < abaixo.size() ? celula(abaixo.get(c), dinheiro) : null;
                    if (v != null) out.add(new Achado<>(v, 3, linha.get(c) + ": " + abaixo.get(c)));
                }
            }
        }
    }

    /** Célula que contém só um número (com R$, "horas" ou o valor por extenso entre parênteses). */
    private static BigDecimal celula(String s, boolean dinheiro) {
        String n = normalizar(s).replaceAll("\\([^)]*\\)", " ").trim();
        String re = dinheiro ? "^(?:r\\$\\s*)?" + NUM + "\\s*(?:/\\s*h(?:ora)?|por hora)?$"
                             : "^" + NUM + "\\s*(?:horas?|hrs?|hs|h)?\\.?$";
        Matcher m = Pattern.compile(re).matcher(n);
        BigDecimal v = m.find() ? numero(m.group(1)) : null;
        return v == null || v.signum() <= 0 ? null : v;
    }

    private static void somar(List<Achado<BigDecimal>> l, String num, int peso, String linha, int pos) {
        BigDecimal v = numero(num);
        if (v.signum() > 0) l.add(new Achado<>(v, peso, recorte(linha, pos)));
    }

    static BigDecimal numero(String s) {
        if (s.contains(",")) s = s.replace(".", "").replace(',', '.');
        else if (s.matches("\\d{1,3}(\\.\\d{3})+")) s = s.replace(".", "");
        return new BigDecimal(s);
    }

    private static void lerDatas(String linha, String n, List<Achado<LocalDate>> out) {
        Matcher m = DATA_EXTENSO.matcher(n);
        while (m.find()) data(out, m, MESES.indexOf(m.group(2)) + 1, linha, n, true);
        m = DATA_NUMERICA.matcher(n);
        while (m.find()) data(out, m, Integer.parseInt(m.group(2)), linha, n, false);
    }

    private static void data(List<Achado<LocalDate>> out, Matcher m, int mes, String linha, String n, boolean extenso) {
        int ano = Integer.parseInt(m.group(3));
        if (ano < 100) ano += 2000;
        if (ano < 2000 || ano > 2100) return;
        LocalDate d;
        try {
            d = LocalDate.of(ano, mes, Integer.parseInt(m.group(1)));
        } catch (DateTimeException e) {
            return;
        }
        String antes = n.substring(Math.max(0, m.start() - 45), m.start());
        if (DATA_RUIM.matcher(antes).find()) return;      // validade, início, lei etc. não são a data da proposta
        int peso = 1;
        if (antes.matches(".*\\bdata( da proposta| de emissao| do documento)?\\s*[:|-]?\\s*$")) peso = 4;
        else if (extenso && antes.matches("^[a-z .'/-]{3,40},\\s*$")) peso = 3;      // "São Paulo, 28 de dezembro de 2026"
        out.add(new Achado<>(d, peso, recorte(linha, m.start())));
    }

    private static <T> Achado<T> melhor(List<Achado<T>> l) {
        Achado<T> r = null;
        for (Achado<T> a : l) if (r == null || a.peso > r.peso) r = a;
        return r;
    }

    private static boolean ambiguo(List<Achado<BigDecimal>> l, Achado<BigDecimal> escolhido) {
        for (Achado<BigDecimal> a : l)
            if (a.peso == escolhido.peso && a.valor.compareTo(escolhido.valor) != 0) return true;
        return false;
    }

    private static String recorte(String s, int pos) {
        int ini = Math.max(0, pos - 50), fim = Math.min(s.length(), pos + 110);
        return (ini > 0 ? "…" : "") + s.substring(ini, fim).trim() + (fim < s.length() ? "…" : "");
    }

    /** Minúsculas e sem acento, mantendo o mesmo comprimento do texto original. */
    static String normalizar(String s) {
        StringBuilder sb = new StringBuilder(s.length());
        for (char c : s.toCharArray()) {
            String d = Normalizer.normalize(String.valueOf(c), Normalizer.Form.NFD);
            sb.append(Character.toLowerCase(d.charAt(0)));
        }
        return sb.toString();
    }
}
