package me.kennydev.antixray;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.LongSupplier;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** Liga o detector ao servidor: classifica o bloco, avisa a staff, grava o log e roda o comando. */
public final class AntiXray {
    static final Logger LOG = LoggerFactory.getLogger("kAntiXray");
    static final String PREFIXO = "\u00a7c[\u00a74kAntiXray\u00a7c]\u00a76 ";
    private static final Path PASTA = Path.of("config", "kantixray");
    private static final DateTimeFormatter HORA = DateTimeFormatter.ofPattern("dd-MM-yyyy HH:mm:ss");

    /** -1 = nao interessa, -2 = rocha, 0 ou mais = indice do minerio. */
    private static final int IGNORAR = -1, ROCHA = -2;

    private static Config config;
    private static Detector detector;
    private static final IdentityHashMap<Block, Integer> tipos = new IdentityHashMap<>();
    private static ExecutorService trabalhador;
    private static boolean desligado;
    /** Trocado so nos testes. */
    static LongSupplier relogio = System::currentTimeMillis;

    private AntiXray() {}

    /** Chamado quando o mod carrega, para a config ja existir antes de alguem minerar. */
    public static void iniciar() {
        if (config == null) {
            config = Config.carregar(PASTA.resolve("config.txt"));
            for (String p : config.problemas) {
                LOG.warn("Config: {}", p);
            }
            LOG.info("Ativado. Feito por KennyDev.");
        }
    }

    /** Ao carregar, os blocos dos outros mods ainda nao existem; por isso a lista de minerios sai so aqui. */
    private static void preparar() {
        if (detector != null) {
            return;
        }
        iniciar();
        config.descobrir(ids());
        detector = new Detector(config, trabalhador());
        LOG.info("Vigiando {} minerios: {}", config.minerios.size(), nomes());
    }

    private static List<String> ids() {
        List<String> ids = new ArrayList<>();
        for (Block b : BuiltInRegistries.BLOCK) {
            ids.add(BuiltInRegistries.BLOCK.getKey(b).toString());
        }
        return ids;
    }

    private static String nomes() {
        return String.join(", ", config.minerios.stream().map(Config.Minerio::nome).toList());
    }

    static List<String> recarregar() {
        config = null;
        detector = null;
        tipos.clear();
        desligado = false;
        preparar();
        return config.problemas;
    }

    /** Chamado pelo mixin depois que o jogador quebrou um bloco com sucesso. */
    public static void quebrou(ServerPlayer jogador, ServerLevel mundo, BlockPos pos, BlockState antes) {
        if (desligado) {
            return;
        }
        try {
            // Jogador falso de mod (quarry, robo...) usa uma subclasse; aqui so interessa gente.
            if (jogador.getClass() != ServerPlayer.class || jogador.isCreative()) {
                return;
            }
            preparar();
            int tipo = tipo(antes);
            if (tipo == IGNORAR || mundo.getBlockState(pos) == antes) {
                return;
            }
            Detector.Aviso aviso = detector.quebrou(
                jogador.getUUID(), jogador.getGameProfile().name(), mundo.dimension().identifier().toString(),
                pos.getX(), pos.getY(), pos.getZ(), Math.max(tipo, -1), tipo == ROCHA,
                new Leitor(mundo), relogio.getAsLong());
            if (aviso != null) {
                avisar(mundo.getServer(), aviso);
            }
        } catch (Throwable t) {
            // Um erro aqui nunca pode atrapalhar quem esta jogando.
            desligado = true;
            LOG.error("Erro inesperado; a deteccao foi desligada ate /kxray recarregar ou o servidor reiniciar.", t);
        }
    }

    private record Leitor(ServerLevel mundo) implements Detector.Mundo {
        @Override
        public boolean aberto(int x, int y, int z) {
            return !mundo.getBlockState(new BlockPos(x, y, z)).isSolidRender();
        }

        @Override
        public void ler(Terreno t) {
            BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
            BlockState ultimo = null;
            short valor = Terreno.OUTRO;
            for (int dx = 0; dx < Terreno.LADO; dx++) {
                for (int dz = 0; dz < Terreno.LADO; dz++) {
                    int x = t.x0 + dx, z = t.z0 + dz;
                    // Nunca carregar chunk so para olhar.
                    LevelChunk chunk = mundo.hasChunk(x >> 4, z >> 4) ? mundo.getChunk(x >> 4, z >> 4) : null;
                    for (int dy = 0; dy < Terreno.ALTO; dy++) {
                        int i = Terreno.indice(dx, dy, dz);
                        if (chunk == null) {
                            t.celulas[i] = Terreno.OUTRO;
                            continue;
                        }
                        BlockState estado = chunk.getBlockState(pos.set(x, t.y0 + dy, z));
                        if (estado != ultimo) {
                            ultimo = estado;
                            int tipo = tipo(estado);
                            valor = tipo >= 0 ? (short) (tipo + 1) : tipo == ROCHA ? Terreno.SOLIDO
                                : estado.isSolidRender() ? Terreno.OUTRO : Terreno.ABERTO;
                        }
                        t.celulas[i] = valor;
                    }
                }
            }
        }
    }

    private static int tipo(BlockState estado) {
        Integer t = tipos.get(estado.getBlock());
        if (t == null) {
            t = classificar(estado.getBlock());
            tipos.put(estado.getBlock(), t);
        }
        return t;
    }

    private static int classificar(Block bloco) {
        String id = BuiltInRegistries.BLOCK.getKey(bloco).toString();
        for (int i = 0; i < config.minerios.size(); i++) {
            if (config.minerios.get(i).blocos().contains(id)) {
                return i;
            }
        }
        return config.rochas.contains(id) ? ROCHA : IGNORAR;
    }

    private static String nome(int grupo) {
        return grupo == Detector.GERAL ? "minerios em geral" : config.minerios.get(grupo).nome();
    }

    private static String grupos(int n) {
        return n + (n == 1 ? " grupo escondido" : " grupos escondidos");
    }

    private static String vezes(double v) {
        if (v > 50) {
            return "mais de 50x o normal deste terreno";
        }
        return String.format(Locale.ROOT, v >= 10 ? "%.0f" : "%.1f", v).replace('.', ',') + "x o normal deste terreno";
    }

    private static void avisar(MinecraftServer servidor, Detector.Aviso aviso) {
        Detector.Analise a = aviso.analise();
        Detector.Veio v = aviso.veio();
        String nome = aviso.perfil().nome;
        boolean muito = a.nivel() == Detector.Nivel.MUITO_SUSPEITO;
        String medida = nome(a.grupo()) + ": " + grupos(a.veios()) + " em " + a.blocos()
            + " blocos, " + vezes(a.vezes());
        String onde = v.x + " " + v.y + " " + v.z + " (" + v.dimensao + ")";
        String nivel = muito ? "MUITO SUSPEITO" : "SUSPEITO";

        LOG.warn("{} esta {} de Xray. {}. Ultimo grupo: {}", nome, nivel, medida, onde);
        if (config.log) {
            gravar(nome, nivel + " | " + medida + " | " + onde);
        }
        if (config.avisarStaff || !config.staffExtra.isEmpty()) {
            Component texto = Component.literal(PREFIXO + "\u00a7b" + nome + (muito ? " \u00a7c[Muito suspeito]" : " \u00a7e[Suspeito]")
                + "\u00a76 de Xray. " + medida + ". \u00a77" + onde);
            for (ServerPlayer p : servidor.getPlayerList().getPlayers()) {
                boolean op = config.avisarStaff && servidor.getPlayerList().isOp(p.nameAndId());
                if (op || config.staffExtra.contains(p.getGameProfile().name().toLowerCase(Locale.ROOT))) {
                    p.sendSystemMessage(texto);
                }
            }
        }
        if (muito && !config.comando.isEmpty()) {
            String comando = config.comando.replace("%player%", nome);
            LOG.warn("Executando o comando configurado: {}", comando);
            // No fim do tick: um kick ou ban no meio da quebra do bloco daria problema.
            servidor.schedule(new net.minecraft.server.TickTask(servidor.getTickCount(),
                () -> servidor.getCommands().performPrefixedCommand(servidor.createCommandSourceStack(), comando)));
        }
    }

    /** Uma thread separada para gravar o log e fazer a conta do terreno, fora do tick do servidor. */
    private static ExecutorService trabalhador() {
        if (trabalhador == null) {
            trabalhador = Executors.newSingleThreadExecutor(r -> {
                Thread t = new Thread(r, "kAntiXray");
                t.setDaemon(true);
                t.setPriority(Thread.MIN_PRIORITY);
                return t;
            });
        }
        return trabalhador;
    }

    private static void gravar(String nome, String linha) {
        String texto = "[" + LocalDateTime.now().format(HORA) + "] " + linha + System.lineSeparator();
        Path arquivo = PASTA.resolve("logs").resolve(nome.replaceAll("[^A-Za-z0-9_.-]", "_") + ".txt");
        trabalhador().execute(() -> {
            try {
                Files.createDirectories(arquivo.getParent());
                Files.writeString(arquivo, texto, StandardCharsets.UTF_8, StandardOpenOption.CREATE, StandardOpenOption.APPEND);
            } catch (IOException e) {
                LOG.warn("Nao deu para gravar {}: {}", arquivo, e.toString());
            }
        });
    }

    /** Linhas do /kxray: um resumo por jogador, os mais suspeitos primeiro. */
    static List<String> resumo() {
        preparar();
        record Linha(Detector.Analise a, String texto) {}
        List<Linha> linhas = new ArrayList<>();
        for (Detector.Perfil p : detector.perfis()) {
            Detector.Analise pior = detector.analisar(p, Detector.GERAL);
            if (pior.escondidos() == 0) {
                continue;
            }
            for (int g = 0; g < config.minerios.size(); g++) {
                Detector.Analise a = detector.analisar(p, g);
                if (a.nivel().compareTo(pior.nivel()) > 0 || a.nivel() == pior.nivel() && a.sorte() < pior.sorte()) {
                    pior = a;
                }
            }
            linhas.add(new Linha(pior, "\u00a7b" + p.nome + " " + descrever(pior)));
        }
        linhas.sort(Comparator.comparing((Linha l) -> l.a().nivel()).reversed().thenComparingDouble(l -> l.a().sorte()));
        List<String> r = new ArrayList<>();
        r.add(PREFIXO + (desligado ? "\u00a7cDeteccao desligada por um erro; veja o console." : linhas.isEmpty()
            ? "Ninguem encontrou grupos de minerio escondidos ainda." : "Quem encontrou grupos de minerio escondidos:"));
        for (int i = 0; i < Math.min(10, linhas.size()); i++) {
            r.add(linhas.get(i).texto());
        }
        return r;
    }

    static List<String> detalhes(ServerPlayer jogador) {
        preparar();
        List<String> r = new ArrayList<>();
        Detector.Perfil p = detector.perfil(jogador.getUUID());
        String nome = jogador.getGameProfile().name();
        if (p == null) {
            r.add(PREFIXO + "\u00a7b" + nome + "\u00a76 ainda nao minerou nada.");
            return r;
        }
        r.add(PREFIXO + "\u00a7b" + nome + "\u00a76: " + p.blocos + " blocos cavados.");
        for (int g = Detector.GERAL; g < config.minerios.size(); g++) {
            Detector.Analise a = detector.analisar(p, g);
            if (a.escondidos() + a.expostos() > 0 || g == Detector.GERAL) {
                r.add(descrever(a));
            }
        }
        r.add("\u00a77Ultimos grupos de minerio (quantidade e lugar):");
        for (int i = p.veios.size() - 1; i >= Math.max(0, p.veios.size() - 5); i--) {
            Detector.Veio v = p.veios.get(i);
            r.add("\u00a77- " + nome(v.grupo) + " (" + v.tamanho + ") em " + v.x + " " + v.y + " " + v.z
                + (v.exposto ? ", dava para ver" : ", escondido"));
        }
        return r;
    }

    private static String descrever(Detector.Analise a) {
        String nivel = switch (a.nivel()) {
            case NADA -> "\u00a7a[Normal]";
            case SUSPEITO -> "\u00a7e[Suspeito]";
            case MUITO_SUSPEITO -> "\u00a7c[Muito suspeito]";
        };
        return nivel + "\u00a7f " + nome(a.grupo()) + ": " + grupos(a.escondidos()) + ", " + a.expostos() + (a.expostos() == 1 ? " visivel" : " visiveis")
            + (a.nivel() == Detector.Nivel.NADA ? "" : "; " + a.veios() + " em " + a.blocos() + " blocos, " + vezes(a.vezes()));
    }
}
