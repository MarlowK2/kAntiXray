package me.kennydev.antixray.loader;

import me.kennydev.antixray.AntiXray;
import net.minecraftforge.fml.common.Mod;

@Mod("kantixray")
public final class Forge {
    public Forge() {
        AntiXray.iniciar();
    }
}
