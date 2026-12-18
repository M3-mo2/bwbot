package hello18;

import net.minecraft.client.Minecraft;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.common.event.FMLInitializationEvent;

@Mod(modid = "hello18", version = "0.0.1")
public class Hello18 {
    @Mod.EventHandler
    public void init(FMLInitializationEvent event) {
        if (Minecraft.getMinecraft().thePlayer != null) {
            System.out.println("hello18 ready");
        }
    }
}
