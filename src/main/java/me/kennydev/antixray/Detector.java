package me.kennydev.antixray;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Executor;

/**
 * Decide se alguem minera como quem usa xray. Nao depende do Minecraft.
 *
 * Quem usa xray cava direto ate minerios que nao davam para ver. Entao so contam os veios que
 * estavam totalmente cobertos, e a pergunta e: a pessoa achou muito mais veios do que um tunel
 * comum acharia cavando os mesmos blocos naquele mesmo terreno?
 */
public final class Detector {
    public interface Mundo {
        /** Da para ver atraves do bloco (ar, agua, lava, vidro...)? */
        boolean aberto(int x, int y, int z);

        /** Preenche as celulas do terreno: SOLIDO, ABERTO, OUTRO ou o numero do minerio + 1. */
        void ler(Terreno terreno);
    }

    public enum Nivel { NADA, SUSPEITO, MUITO_SUSPEITO }

    /** Indice que representa todos os minerios somados. */
    public static final int GERAL = -1;

    public static final class Veio {
        public final int grupo;
        public final String dimensao;
        public final int x, y, z;
        public boolean exposto;
        /** Achado fora do terreno ja lido (servidor atrasado ou jogador muito rapido): nao da para comparar. */
        boolean semTerreno;
        public int tamanho;
        final long blocos;
        final double esperado, esperadoGeral;
        long ultimaQuebra;
        private int minX, minY, minZ, maxX, maxY, maxZ;
        private final List<int[]> minerios = new ArrayList<>(4);

        Veio(int grupo, String dimensao, int x, int y, int z, long blocos, double esperado, double esperadoGeral) {
            this.grupo = grupo;
            this.dimensao = dimensao;
            this.x = minX = maxX = x;
            this.y = minY = maxY = y;
            this.z = minZ = maxZ = z;
            this.blocos = blocos;
            this.esperado = esperado;
            this.esperadoGeral = esperadoGeral;
        }

        void juntar(int px, int py, int pz) {
            tamanho++;
            minX = Math.min(minX, px);
            minY = Math.min(minY, py);
            minZ = Math.min(minZ, pz);
            maxX = Math.max(maxX, px);
            maxY = Math.max(maxY, py);
            maxZ = Math.max(maxZ, pz);
            if (minerios.size() >= 256) {
                minerios.remove(0);
            }
            minerios.add(new int[] {px, py, pz});
        }

        boolean perto(int px, int py, int pz) {
            int u = UNIR_VEIO;
            if (px < minX - u || px > maxX + u || py < minY - u || py > maxY + u || pz < minZ - u || pz > maxZ + u) {
                return false;
            }
            for (int[] m : minerios) {
                if (Math.abs(m[0] - px) <= u && Math.abs(m[1] - py) <= u && Math.abs(m[2] - pz) <= u) {
                    return true;
                }
            }
            return false;
        }
    }

    public static final class Perfil {
        public final UUID id;
        public String nome;
        /** Total de blocos quebrados, minerio incluido. */
        public long blocos;
        long ultimaAtividade;
        String dimensao = "";
        final HashSet<Long> cavados = new HashSet<>();
        final long[] ordem = new long[MAX_CAVADOS];
        int proximo;
        public final List<Veio> veios = new ArrayList<>();

        // Quantos veios de cada minerio um tunel comum teria achado ate aqui.
        final double[] esperado;
        double esperadoGeral;
        double[][] taxa;
        final double[] taxaGeral = new double[2];
        /** Blocos ainda nao somados: [0] abriram uma coluna nova, [1] so aumentaram a altura dela. */
        final long[] semSomar = new long[2];
        volatile double[][] taxaNova;
        int lidoX, lidoY, lidoZ;
        boolean leu;
        long lidoEm;

        Nivel avisado = Nivel.NADA;
        long avisadoEm = Long.MIN_VALUE / 2;

        Perfil(UUID id, int minerios) {
            this.id = id;
            this.esperado = new double[minerios];
        }

        void cavou(long pos) {
            if (cavados.add(pos)) {
                if (cavados.size() > MAX_CAVADOS) {
                    cavados.remove(ordem[proximo]);
                }
                ordem[proximo] = pos;
                proximo = (proximo + 1) % MAX_CAVADOS;
            }
        }

        /** Soma o que era esperado nos blocos cavados desde a ultima conta. */
        void somar() {
            double[][] nova = taxaNova;
            if (taxa == null) {
                if (nova == null) {
                    return; // o terreno ainda esta sendo calculado; esses blocos contam depois
                }
                usar(nova);
            }
            for (int i = 0; i < esperado.length; i++) {
                esperado[i] += taxa[0][i] * semSomar[0] + taxa[1][i] * semSomar[1];
            }
            esperadoGeral += taxaGeral[0] * semSomar[0] + taxaGeral[1] * semSomar[1];
            semSomar[0] = semSomar[1] = 0;
            if (nova != null && nova != taxa) {
                usar(nova);
            }
        }

        private void usar(double[][] nova) {
            taxa = nova;
            for (int k = 0; k < 2; k++) {
                taxaGeral[k] = 0;
                for (double t : nova[k]) {
                    taxaGeral[k] += t;
                }
            }
        }

        void mudouDeDimensao(String nova) {
            somar();
            dimensao = nova;
            cavados.clear();
            proximo = 0;
            leu = false;
            taxa = null;
            taxaNova = null;
            semSomar[0] = semSomar[1] = 0;
        }
    }

    /**
     * O que mostrar sobre um jogador e um minerio (ou GERAL). vezes diz quantas vezes acima do normal
     * do terreno, ou -1 se faltam dados; veios e blocos sao os do trecho que gerou essa conta, e sorte
     * e o log10 da chance de ele acontecer sem xray.
     */
    public record Analise(int grupo, int escondidos, int expostos, double vezes, int veios, long blocos, double sorte, Nivel nivel) {}

    public record Aviso(Perfil perfil, Veio veio, Analise analise) {}

    /** Minerios iguais a ate esta distancia sao o mesmo veio. */
    static final int UNIR_VEIO = 3;
    /** Quantos blocos cavados ficam lembrados por jogador. */
    static final int MAX_CAVADOS = 8192;
    private static final int VEIOS_POR_MINERIO = 64;
    /** Minimo de veios para avisar em cada nivel, por mais improvavel que pareca. */
    private static final int MINIMO_SUSPEITO = 4, MINIMO_MUITO = 7;
    /** Le o terreno de novo depois de andar isto, no maximo uma vez por segundo por jogador e 10 no servidor. */
    private static final int ANDAR = 12, ANDAR_Y = 4;
    private static final long INTERVALO_MS = 1000, INTERVALO_SERVIDOR_MS = 100;

    private final Map<UUID, Perfil> perfis = new HashMap<>();
    private final Executor calculo;
    private Config config;
    private int minerios;
    private long ultimaLeitura = Long.MIN_VALUE / 2;
    private int limpeza;

    public Detector(Config config, Executor calculo) {
        this.calculo = calculo;
        trocarConfig(config);
    }

    /** Troca a config. Os minerios podem ter mudado de numero, entao o historico recomeca. */
    public void trocarConfig(Config nova) {
        this.config = nova;
        this.minerios = nova.minerios.size();
        perfis.clear();
    }

    /**
     * Registra uma quebra. grupo e o numero do minerio, ou -1; rocha diz se o bloco conta como
     * escavacao. Devolve um aviso quando ha algo novo para contar a staff, senao null.
     */
    public Aviso quebrou(UUID id, String nome, String dimensao, int x, int y, int z,
                         int grupo, boolean rocha, Mundo mundo, long agora) {
        if (++limpeza >= 5000) {
            limpeza = 0;
            limparAntigos(agora);
        }
        Perfil p = perfis.computeIfAbsent(id, i -> new Perfil(i, minerios));
        p.nome = nome;
        p.ultimaAtividade = agora;
        if (!p.dimensao.equals(dimensao)) {
            p.mudouDeDimensao(dimensao);
        }

        long pos = chave(x, y, z);
        // Bloco recolocado num lugar que a propria pessoa ja tinha cavado: nao diz nada.
        if (p.cavados.contains(pos)) {
            return null;
        }
        boolean exposto = grupo >= 0 && exposto(p, mundo, x, y, z);
        p.cavou(pos);
        if (grupo < 0 && !rocha) {
            return null;
        }

        Veio veio = grupo < 0 ? null : procurar(p, grupo, x, y, z);
        boolean novo = grupo >= 0 && veio == null;
        if (novo) {
            p.somar();
            expirar(p, agora);
            veio = new Veio(grupo, dimensao, x, y, z, p.blocos, p.esperado[grupo], p.esperadoGeral);
            veio.semTerreno = p.taxa == null || Math.abs(x - p.lidoX) > Terreno.RAIO || Math.abs(z - p.lidoZ) > Terreno.RAIO
                || Math.abs(y - p.lidoY) > Terreno.RAIO_Y;
            guardar(p, veio);
        }
        if (veio != null) {
            veio.juntar(x, y, z);
            veio.exposto |= exposto;
            veio.ultimaQuebra = agora;
        }
        p.blocos++;
        p.semSomar[p.cavados.contains(chave(x, y + 1, z)) || p.cavados.contains(chave(x, y - 1, z)) ? 1 : 0]++;
        olharTerreno(p, mundo, x, y, z, agora);
        return novo && !veio.exposto ? avisar(p, veio, agora) : null;
    }

    private static Veio procurar(Perfil p, int grupo, int x, int y, int z) {
        for (int i = p.veios.size() - 1; i >= 0; i--) {
            Veio v = p.veios.get(i);
            if (v.grupo == grupo && v.dimensao.equals(p.dimensao) && v.perto(x, y, z)) {
                return v;
            }
        }
        return null;
    }

    private static void guardar(Perfil p, Veio novo) {
        int iguais = 0, maisAntigo = -1;
        for (int i = p.veios.size() - 1; i >= 0; i--) {
            if (p.veios.get(i).grupo == novo.grupo) {
                iguais++;
                maisAntigo = i;
            }
        }
        if (iguais >= VEIOS_POR_MINERIO) {
            p.veios.remove(maisAntigo);
        }
        p.veios.add(novo);
    }

    private void olharTerreno(Perfil p, Mundo mundo, int x, int y, int z, long agora) {
        boolean longe = !p.leu || Math.abs(x - p.lidoX) >= ANDAR || Math.abs(z - p.lidoZ) >= ANDAR || Math.abs(y - p.lidoY) >= ANDAR_Y;
        if (!longe || p.leu && agora - p.lidoEm < INTERVALO_MS || agora - ultimaLeitura < INTERVALO_SERVIDOR_MS) {
            return;
        }
        p.leu = true;
        p.lidoX = x;
        p.lidoY = y;
        p.lidoZ = z;
        p.lidoEm = ultimaLeitura = agora;

        Terreno t = new Terreno(x, y, z);
        mundo.ler(t);
        for (int i = 0, n = p.cavados.size(); i < n; i++) {
            long c = p.ordem[i];
            t.fechar((int) (c >> 38), (int) (c << 52 >> 52), (int) (c << 26 >> 38));
        }
        // O que a pessoa ja minerou tambem fazia parte do terreno.
        for (Veio v : p.veios) {
            if (v.dimensao.equals(p.dimensao)) {
                for (int[] m : v.minerios) {
                    t.por(m[0], m[1], m[2], (short) (v.grupo + 1));
                }
            }
        }
        String dimensao = p.dimensao;
        int total = minerios;
        p.somar();
        calculo.execute(() -> {
            double[][] taxas = t.taxas(total);
            if (p.dimensao.equals(dimensao)) {
                p.taxaNova = taxas;
            }
        });
    }

    /** Tem lado aberto que nao foi a propria pessoa que abriu? Entao dava para ver sem xray. */
    private static boolean exposto(Perfil p, Mundo mundo, int x, int y, int z) {
        return aberto(p, mundo, x + 1, y, z) || aberto(p, mundo, x - 1, y, z)
            || aberto(p, mundo, x, y + 1, z) || aberto(p, mundo, x, y - 1, z)
            || aberto(p, mundo, x, y, z + 1) || aberto(p, mundo, x, y, z - 1);
    }

    private static boolean aberto(Perfil p, Mundo mundo, int x, int y, int z) {
        return !p.cavados.contains(chave(x, y, z)) && mundo.aberto(x, y, z);
    }

    private Aviso avisar(Perfil p, Veio veio, long agora) {
        Analise a = analisar(p, veio.grupo);
        Analise geral = analisar(p, GERAL);
        if (geral.nivel().compareTo(a.nivel()) > 0) {
            a = geral;
        }
        if (a.nivel() == Nivel.NADA) {
            return null;
        }
        // Um aviso por jogador, nao por minerio; antes do prazo, so se a situacao piorar.
        boolean venceu = agora - p.avisadoEm >= config.repetirAvisoMs;
        if (!venceu && a.nivel().compareTo(p.avisado) <= 0) {
            return null;
        }
        p.avisado = a.nivel();
        p.avisadoEm = agora;
        return new Aviso(p, veio, a);
    }

    /**
     * Procura, terminando no ultimo veio, o trecho mais dificil de explicar por sorte. Olhar varios
     * tamanhos de trecho impede que cavar a toa antes (ou depois) esconda o xray.
     */
    public Analise analisar(Perfil p, int grupo) {
        List<Veio> v = new ArrayList<>();
        int expostos = 0, escondidos = 0;
        for (Veio q : p.veios) {
            if (grupo == GERAL || q.grupo == grupo) {
                if (q.exposto) {
                    expostos++;
                } else {
                    escondidos++;
                    if (!q.semTerreno) {
                        v.add(q);
                    }
                }
            }
        }
        Veio fim = v.isEmpty() ? null : v.get(v.size() - 1);
        double melhor = 0, vezes = -1;
        int veios = 0;
        long blocos = 0;
        Nivel nivel = Nivel.NADA;
        for (int n = 3; n < v.size() && n <= 60; n++) {
            Veio ini = v.get(v.size() - 1 - n);
            double esperado = grupo == GERAL ? fim.esperadoGeral - ini.esperadoGeral : fim.esperado - ini.esperado;
            if (esperado <= 0) {
                continue; // terreno ainda nao calculado
            }
            double razao = n / esperado;
            double sorte = logSorte(n, esperado);
            Nivel este = razao < config.sensibilidade.vezes ? Nivel.NADA
                : n >= MINIMO_MUITO && sorte <= config.sensibilidade.muito ? Nivel.MUITO_SUSPEITO
                : n >= MINIMO_SUSPEITO && sorte <= config.sensibilidade.suspeito ? Nivel.SUSPEITO : Nivel.NADA;
            if (este.compareTo(nivel) > 0 || este == nivel && sorte < melhor) {
                nivel = este;
                melhor = sorte;
                vezes = razao;
                veios = n;
                blocos = fim.blocos - ini.blocos;
            }
        }
        return new Analise(grupo, escondidos, expostos, vezes, veios, blocos, melhor, nivel);
    }

    /** log10 da chance de achar n veios ou mais por sorte quando se esperava "media" (Poisson). */
    static double logSorte(int n, double media) {
        if (n <= media) {
            return 0;
        }
        double log = -media + n * Math.log(media);
        for (int i = 2; i <= n; i++) {
            log -= Math.log(i);
        }
        double soma = 1, termo = 1;
        for (int i = n + 1; termo > 1e-9 && i < n + 500; i++) {
            termo *= media / i;
            soma += termo;
        }
        return (log + Math.log(soma)) / Math.log(10);
    }

    private void expirar(Perfil p, long agora) {
        p.veios.removeIf(v -> agora - v.ultimaQuebra > config.janelaMs);
    }

    private void limparAntigos(long agora) {
        for (Iterator<Perfil> i = perfis.values().iterator(); i.hasNext(); ) {
            if (agora - i.next().ultimaAtividade > config.janelaMs) {
                i.remove();
            }
        }
    }

    public Perfil perfil(UUID id) {
        return perfis.get(id);
    }

    public Iterable<Perfil> perfis() {
        return perfis.values();
    }

    static long chave(int x, int y, int z) {
        return ((long) x & 0x3FFFFFF) << 38 | ((long) z & 0x3FFFFFF) << 12 | ((long) y & 0xFFF);
    }
}
