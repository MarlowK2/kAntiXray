package me.kennydev.antixray.loader;

import me.kennydev.antixray.AntiXray;
import net.neoforged.fml.common.Mod;

@Mod("kantixray")
public final class NeoForge {
    public NeoForge() {
        AntiXray.iniciar();
    }
}
