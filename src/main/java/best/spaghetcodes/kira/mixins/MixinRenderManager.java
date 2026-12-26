package best.spaghetcodes.kira.mixins;

import best.spaghetcodes.kira.core.CameraController;
import best.spaghetcodes.kira.core.View;
import net.minecraft.client.gui.FontRenderer;
import net.minecraft.client.renderer.entity.RenderManager;
import net.minecraft.client.settings.GameSettings;
import net.minecraft.entity.Entity;
import net.minecraft.world.World;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Les pseudos, les potions lancées, les perles et les flotteurs font face à la caméra, pour {@link CameraController}. */
@Mixin(RenderManager.class)
public class MixinRenderManager {

    @Shadow
    public float playerViewY;

    @Shadow
    public float playerViewX;

    @Inject(method = "cacheActiveRenderInfo", at = @At("RETURN"), require = 0)
    private void faceCamera(
        World world, FontRenderer font, Entity viewer, Entity pointed, GameSettings options, float partialTicks, CallbackInfo ci
    ) {
        View view = CameraController.getView();
        if (view == null) return;
        this.playerViewY = (float) view.getYaw();
        this.playerViewX = (float) view.getPitch();
    }

}
