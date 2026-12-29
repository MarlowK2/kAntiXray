package me.kennydev.antixray.loader;

import me.kennydev.antixray.AntiXray;
import net.fabricmc.api.ModInitializer;

public final class Fabric implements ModInitializer {
    @Override
    public void onInitialize() {
        AntiXray.iniciar();
    }
}
