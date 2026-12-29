package me.kennydev.antixray;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.ArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.List;
import java.util.function.Predicate;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;

/** Registra /kxray, /kxray ver (jogador) e /kxray recarregar. */
public final class Comando {
    private Comando() {}

    /** Commands.getDispatcher() so existe ate a 26.3; por reflexao, o codigo compila em todas. */
    @SuppressWarnings("unchecked")
    public static void registrarAntigo(Commands comandos) {
        try {
            registrar((CommandDispatcher<CommandSourceStack>) Commands.class.getMethod("getDispatcher").invoke(comandos));
        } catch (ReflectiveOperationException e) {
            AntiXray.LOG.warn("O comando /kxray nao foi registrado: {}", e.toString());
        }
    }

    public static void registrar(CommandDispatcher<CommandSourceStack> dispatcher) {
        try {
            if (dispatcher.getRoot().getChild("kxray") != null) {
                return;
            }
            LiteralArgumentBuilder<CommandSourceStack> raiz = Commands.literal("kxray").requires(soStaff())
                .executes(c -> responder(c.getSource(), AntiXray.resumo()))
                .then(Commands.literal("recarregar").executes(c -> {
                    List<String> problemas = AntiXray.recarregar();
                    responder(c.getSource(), List.of(AntiXray.PREFIXO + "Config recarregada."));
                    return responder(c.getSource(), problemas.stream().map(p -> "\u00a7e" + p).toList());
                }));
            try {
                raiz.then(Commands.literal("ver").then(Commands.argument("jogador", argumentoJogador())
                    .executes(c -> responder(c.getSource(), AntiXray.detalhes(jogador(c))))));
            } catch (Throwable t) {
                AntiXray.LOG.warn("/kxray ver indisponivel nesta versao: {}", t.toString());
            }
            dispatcher.register(raiz);
        } catch (Throwable t) {
            // Sem o comando a deteccao, os avisos e o log continuam funcionando.
            AntiXray.LOG.warn("O comando /kxray nao foi registrado.", t);
        }
    }

    // Os metodos do EntityArgument tem os mesmos nomes em todas as versoes, mas a 26.4 mudou os tipos deles.

    private static ArgumentType<?> argumentoJogador() throws ReflectiveOperationException {
        return (ArgumentType<?>) metodo("player", 0).invoke(null);
    }

    private static ServerPlayer jogador(CommandContext<CommandSourceStack> c) throws CommandSyntaxException {
        try {
            return (ServerPlayer) metodo("getPlayer", 2).invoke(null, c, "jogador");
        } catch (InvocationTargetException e) {
            if (e.getCause() instanceof CommandSyntaxException erro) {
                throw erro; // "jogador nao encontrado", na mensagem do proprio jogo
            }
            throw new IllegalStateException(e.getCause());
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e);
        }
    }

    private static Method metodo(String nome, int parametros) throws NoSuchMethodException {
        for (Method m : EntityArgument.class.getMethods()) {
            if (m.getName().equals(nome) && m.getParameterCount() == parametros && Modifier.isStatic(m.getModifiers())) {
                return m;
            }
        }
        throw new NoSuchMethodException("EntityArgument." + nome);
    }

    private static int responder(CommandSourceStack quem, List<String> linhas) {
        for (String linha : linhas) {
            quem.sendSuccess(() -> Component.literal(linha), false);
        }
        return 1;
    }

    /** Operador nivel 2. A constante ficava em Commands e na 26.4 foi para CommandPermissionLevels. */
    @SuppressWarnings("unchecked")
    private static Predicate<CommandSourceStack> soStaff() throws ReflectiveOperationException {
        Object nivel;
        try {
            nivel = Commands.class.getField("LEVEL_GAMEMASTERS").get(null);
        } catch (NoSuchFieldException e) {
            nivel = Class.forName("net.minecraft.commands.CommandPermissionLevels", true, Commands.class.getClassLoader())
                .getField("LEVEL_GAMEMASTERS").get(null);
        }
        for (var m : Commands.class.getMethods()) {
            if (m.getName().equals("hasPermission") && m.getParameterCount() == 1 && m.getParameterTypes()[0].isInstance(nivel)
                    && Predicate.class.isAssignableFrom(m.getReturnType())) {
                return (Predicate<CommandSourceStack>) m.invoke(null, nivel);
            }
        }
        throw new NoSuchMethodException("Commands.hasPermission");
    }
}
