package me.kennydev.antixray;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/** Le config/kantixray/config.txt. Valor invalido vira o padrao, com um aviso no console. */
public final class Config {
    public record Minerio(String nome, Set<String> blocos) {}

    /** vezes: quantas vezes acima do normal; suspeito e muito: log10 da chance de ser so sorte. */
    public enum Sensibilidade {
        BAIXA(2.5, -6, -9), NORMAL(1.7, -4, -7), ALTA(1.5, -3, -5);

        final double vezes, suspeito, muito;

        Sensibilidade(double vezes, double suspeito, double muito) {
            this.vezes = vezes;
            this.suspeito = suspeito;
            this.muito = muito;
        }
    }

    public final List<Minerio> minerios = new ArrayList<>();
    public final Set<String> rochas = new HashSet<>();
    public final Set<String> ignorar = new HashSet<>();
    public final List<String> problemas = new ArrayList<>();
    public boolean automaticos = true;
    public Sensibilidade sensibilidade = Sensibilidade.NORMAL;
    public long janelaMs = 180 * 60_000L;
    public long repetirAvisoMs = 10 * 60_000L;
    public boolean avisarStaff = true;
    public Set<String> staffExtra = new HashSet<>();
    public boolean log = true;
    public String comando = "";

    /** Opcoes que passam da config da 2.0 para a nova. */
    private static final List<String> MANTER = List.of("avisar-staff", "staff-extra", "log", "comando", "repetir-aviso-minutos", "janela-minutos");

    private static final Map<String, String> NOMES = Map.of("coal", "carvao", "iron", "ferro", "copper", "cobre", "gold", "ouro",
        "lapis", "lapis", "diamond", "diamante", "emerald", "esmeralda", "quartz", "quartzo");

    public static final String PADRAO = """
        # kAntiXray - feito por KennyDev
        # Depois de editar, use /kxray recarregar (o historico dos jogadores recomeca do zero).
        versao = 2

        # Avisar no chat os operadores (nivel 2 ou mais) que estiverem online?
        # O console e o log sempre recebem o aviso, mesmo sem ninguem da staff online.
        avisar-staff = true

        # Outros jogadores que tambem recebem o aviso, mesmo sem OP. Separe por virgula.
        staff-extra =

        # Gravar um arquivo por jogador em config/kantixray/logs?
        log = true

        # Comando executado pelo console no nivel MUITO SUSPEITO. Vazio = nenhum (recomendado).
        # Use %player% no lugar do nome. Ex.: comando = kick %player% Mineracao suspeita
        comando =

        # Minutos ate repetir o aviso sobre o mesmo jogador.
        repetir-aviso-minutos = 10

        # Grupos de minerio encontrados ha mais tempo que isto sao esquecidos.
        janela-minutos = 180

        # baixa = so avisa com muita certeza; normal; alta = avisa antes, com mais alarme falso.
        sensibilidade = normal

        # Vigiar sozinho os detritos ancestrais e todo bloco com nome terminado em _ore, inclusive de mods?
        minerios-automaticos = true

        # Blocos que nao devem ser vigiados. Ex.: ignorar = minecraft:coal_ore, minecraft:deepslate_coal_ore
        ignorar =

        # Para vigiar outros blocos, crie linhas  minerio.NOME = blocos  (sem o # no comeco). Exemplo:
        # minerio.ametista = minecraft:budding_amethyst

        # Blocos que contam como escavacao.
        rochas = minecraft:stone, minecraft:deepslate, minecraft:granite, minecraft:diorite, minecraft:andesite, minecraft:tuff, minecraft:calcite, minecraft:dripstone_block, minecraft:dirt, minecraft:gravel, minecraft:sandstone, minecraft:red_sandstone, minecraft:terracotta, minecraft:netherrack, minecraft:basalt, minecraft:smooth_basalt, minecraft:blackstone, minecraft:magma_block, minecraft:soul_sand, minecraft:soul_soil, minecraft:end_stone
        """;

    private Config() {}

    public static Config carregar(Path arquivo) {
        String texto = PADRAO;
        String erro = null;
        try {
            if (Files.exists(arquivo)) {
                texto = Files.readString(arquivo, StandardCharsets.UTF_8);
                Map<String, String> antiga = separar(texto, new ArrayList<>());
                if (!antiga.containsKey("versao") && antiga.containsKey("veios-suspeito")) {
                    Files.copy(arquivo, arquivo.resolveSibling("config-antiga.txt"), StandardCopyOption.REPLACE_EXISTING);
                    texto = atualizar(antiga);
                    Files.writeString(arquivo, texto, StandardCharsets.UTF_8);
                    erro = "atualizada para vigiar todos os minerios; a anterior ficou em config-antiga.txt";
                }
            } else {
                Files.createDirectories(arquivo.getParent());
                Files.writeString(arquivo, PADRAO, StandardCharsets.UTF_8);
            }
        } catch (IOException e) {
            texto = PADRAO;
            erro = "nao deu para ler ou criar " + arquivo + " (" + e + "); usando o padrao";
        }
        Config c = ler(texto);
        if (erro != null) {
            c.problemas.add(erro);
        }
        return c;
    }

    private static String atualizar(Map<String, String> antiga) {
        StringBuilder nova = new StringBuilder();
        for (String linha : PADRAO.split("\n")) {
            int igual = linha.indexOf('=');
            String chave = linha.startsWith("#") || igual < 0 ? "" : linha.substring(0, igual).strip();
            nova.append(MANTER.contains(chave) && antiga.containsKey(chave) ? chave + " = " + antiga.get(chave) : linha).append('\n');
        }
        return nova.toString();
    }

    private static Map<String, String> separar(String texto, List<String> problemas) {
        Map<String, String> v = new LinkedHashMap<>();
        for (String linha : texto.split("\\R")) {
            linha = linha.strip();
            if (linha.startsWith("\uFEFF")) {
                linha = linha.substring(1).strip();
            }
            if (linha.isEmpty() || linha.startsWith("#")) {
                continue;
            }
            int igual = linha.indexOf('=');
            if (igual < 0) {
                problemas.add("linha sem '=': " + linha);
                continue;
            }
            v.put(linha.substring(0, igual).strip().toLowerCase(Locale.ROOT), linha.substring(igual + 1).strip());
        }
        return v;
    }

    public static Config ler(String texto) {
        Config c = new Config();
        Map<String, String> v = separar(texto, c.problemas);
        c.avisarStaff = c.simNao(v, "avisar-staff", true);
        c.log = c.simNao(v, "log", true);
        c.automaticos = c.simNao(v, "minerios-automaticos", true);
        c.staffExtra.addAll(lista(v.getOrDefault("staff-extra", "")));
        c.ignorar.addAll(lista(v.getOrDefault("ignorar", "")));
        c.comando = v.getOrDefault("comando", "");
        c.repetirAvisoMs = c.inteiro(v, "repetir-aviso-minutos", 10, 0) * 60_000L;
        c.janelaMs = c.inteiro(v, "janela-minutos", 180, 1) * 60_000L;
        try {
            c.sensibilidade = Sensibilidade.valueOf(v.getOrDefault("sensibilidade", "").toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException e) {
            c.problemas.add("sensibilidade deve ser baixa, normal ou alta; usando normal");
        }
        for (Map.Entry<String, String> e : v.entrySet()) {
            if (e.getKey().startsWith("minerio.")) {
                for (String bloco : lista(e.getValue())) {
                    c.vigiar(e.getKey().substring("minerio.".length()), bloco);
                }
            }
        }
        if (v.containsKey("rochas")) {
            c.rochas.addAll(lista(v.get("rochas")));
        } else {
            c.problemas.add("falta 'rochas'; usando o padrao");
            c.rochas.addAll(ler(PADRAO).rochas);
        }
        return c;
    }

    private void vigiar(String nome, String bloco) {
        if (ignorar.contains(bloco)) {
            return;
        }
        for (Minerio m : minerios) {
            if (m.nome().equals(nome)) {
                m.blocos().add(bloco);
                return;
            }
        }
        minerios.add(new Minerio(nome, new HashSet<>(Set.of(bloco))));
    }

    /** Acrescenta os minerios que existem neste servidor, juntando as variantes (deepslate, nether...). */
    public void descobrir(Iterable<String> ids) {
        if (!automaticos) {
            return;
        }
        Set<String> ja = new HashSet<>();
        for (Minerio m : minerios) {
            ja.addAll(m.blocos());
        }
        for (String id : ids) {
            if (id.equals("minecraft:ancient_debris") && !ja.contains(id)) {
                vigiar("netherita", id);
            } else if (id.endsWith("_ore") && !ja.contains(id)) {
                String nome = id.substring(id.indexOf(':') + 1, id.length() - "_ore".length())
                    .replaceFirst("^(deepslate|nether|end|netherrack|endstone|end_stone|stone)_", "");
                vigiar(NOMES.getOrDefault(nome, nome), id);
            }
        }
    }

    private boolean simNao(Map<String, String> v, String chave, boolean padrao) {
        String s = v.getOrDefault(chave, "").toLowerCase(Locale.ROOT);
        if (s.equals("true") || s.equals("sim")) {
            return true;
        }
        if (s.equals("false") || s.equals("nao") || s.equals("n\u00e3o")) {
            return false;
        }
        problemas.add(chave + " deve ser true ou false; usando " + padrao);
        return padrao;
    }

    private int inteiro(Map<String, String> v, String chave, int padrao, int minimo) {
        try {
            int n = Integer.parseInt(v.getOrDefault(chave, ""));
            if (n >= minimo && n <= 100_000) {
                return n;
            }
        } catch (NumberFormatException e) {
            // cai no aviso abaixo
        }
        problemas.add(chave + " invalido; usando " + padrao);
        return padrao;
    }

    private static List<String> lista(String s) {
        List<String> r = new ArrayList<>();
        for (String x : s.split(",")) {
            x = x.strip();
            if (!x.isEmpty()) {
                r.add(x.toLowerCase(Locale.ROOT));
            }
        }
        return r;
    }
}
