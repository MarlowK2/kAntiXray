package me.kennydev.antixray.mixin;

import java.util.HashMap;
import java.util.Map;
import me.kennydev.antixray.AntiXray;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.ServerPlayerGameMode;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** destroyBlock e igual em Fabric, Forge e NeoForge, da 26.1 a 26.4; por isso um .jar serve para todos. */
@Mixin(ServerPlayerGameMode.class)
abstract class ServerPlayerGameModeMixin {
    @Shadow @Final protected ServerPlayer player;
    @Shadow protected ServerLevel level;

    /** Mods de quebrar o veio inteiro chamam destroyBlock dentro de destroyBlock; por isso um mapa. */
    @Unique private final Map<Long, BlockState> kantixray$antes = new HashMap<>();

    @Inject(method = "destroyBlock", at = @At("HEAD"))
    private void kantixray$antesDeQuebrar(BlockPos pos, CallbackInfoReturnable<Boolean> cir) {
        if (this.kantixray$antes.size() > 512) {
            this.kantixray$antes.clear();
        }
        this.kantixray$antes.put(pos.asLong(), this.level.getBlockState(pos));
    }

    @Inject(method = "destroyBlock", at = @At("RETURN"))
    private void kantixray$depoisDeQuebrar(BlockPos pos, CallbackInfoReturnable<Boolean> cir) {
        BlockState antes = this.kantixray$antes.remove(pos.asLong());
        if (antes != null && cir.getReturnValueZ()) {
            AntiXray.quebrou(this.player, this.level, pos, antes);
        }
    }
}
