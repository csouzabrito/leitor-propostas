package br.com.itsingular.propostas;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Dados de um arquivo de proposta. Campos nulos = não encontrados no documento. */
public class Proposta {
    public int its;
    public String arquivo;
    public String rc;                   // ex.: RC00013881
    public String pasta;
    public String tipo = "";            // Comercial, Técnica ou vazio
    public BigDecimal horas;
    public BigDecimal valorHora;
    public BigDecimal valorTotalInformado;
    public LocalDate data;
    /** Trecho do documento de onde cada campo saiu, para conferência. */
    public final Map<String, String> trechos = new LinkedHashMap<>();
    public final List<String> avisos = new ArrayList<>();
    public String erro;

    public BigDecimal total() {
        return horas == null || valorHora == null ? null : horas.multiply(valorHora);
    }

    public Map<String, Object> paraMapa() {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("its", its);
        m.put("arquivo", arquivo);
        m.put("pasta", pasta);
        m.put("rc", rc);
        m.put("tipo", tipo);
        m.put("horas", horas);
        m.put("valorHora", valorHora);
        m.put("total", total());
        m.put("data", data == null ? null : data.toString());
        m.put("trechos", trechos);
        m.put("avisos", avisos);
        m.put("erro", erro);
        return m;
    }
}
