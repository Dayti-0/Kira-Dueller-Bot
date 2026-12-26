package best.spaghetcodes.kira.mixins;

import best.spaghetcodes.kira.core.CameraController;
import best.spaghetcodes.kira.core.View;
import net.minecraft.client.renderer.ActiveRenderInfo;
import net.minecraft.entity.player.EntityPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Les particules sont des images plates, que le jeu tourne vers le regard du joueur. Vues de côté, elles
 * disparaîtraient : avec {@link CameraController}, elles font face à la caméra.
 */
@Mixin(ActiveRenderInfo.class)
public class MixinActiveRenderInfo {

    @Shadow
    private static float rotationX;

    @Shadow
    private static float rotationXZ;

    @Shadow
    private static float rotationZ;

    @Shadow
    private static float rotationYZ;

    @Shadow
    private static float rotationXY;

    /** Le même calcul que celui du jeu, avec les angles de la caméra. */
    @Inject(method = "updateRenderInfo", at = @At("RETURN"), require = 0)
    private static void faceCamera(EntityPlayer player, boolean isFacingPlayer, CallbackInfo ci) {
        View view = CameraController.getView();
        if (view == null) return;
        double yaw = Math.toRadians(view.getYaw());
        double pitch = Math.toRadians(view.getPitch());
        rotationX = (float) Math.cos(yaw);
        rotationXZ = (float) Math.cos(pitch);
        rotationZ = (float) Math.sin(yaw);
        rotationYZ = (float) (-Math.sin(yaw) * Math.sin(pitch));
        rotationXY = (float) (Math.cos(yaw) * Math.sin(pitch));
    }

}
