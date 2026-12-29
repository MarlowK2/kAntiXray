package me.kennydev.antixray.mixin;

import com.mojang.brigadier.CommandDispatcher;
import me.kennydev.antixray.Comando;
import net.minecraft.commands.CommandBuildContext;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Commands.class)
abstract class CommandsMixin {
    @Unique private static boolean kantixray$novo;

    /** 26.4 em diante: os comandos sao registrados neste metodo. Nas anteriores ele nao existe. */
    @Inject(method = "registerVanillaCommands", at = @At("RETURN"), require = 0, expect = 0)
    private static void kantixray$registrarNovo(CommandDispatcher<CommandSourceStack> dispatcher,
            Commands.CommandSelection selecao, CommandBuildContext contexto, CallbackInfo ci) {
        kantixray$novo = true;
        Comando.registrar(dispatcher);
    }

    /** Da 26.1 a 26.3: os comandos sao registrados no construtor. */
    @Inject(method = "<init>", at = @At("RETURN"), require = 0, expect = 0)
    private void kantixray$registrarAntigo(CallbackInfo ci) {
        if (!kantixray$novo) {
            Comando.registrarAntigo((Commands) (Object) this);
        }
    }
}
