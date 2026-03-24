package team.smartstreamlabs.antiafk.mixin;

import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.text.Text;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import team.smartstreamlabs.antiafk.AFKManager;
import team.smartstreamlabs.antiafk.AntiAfkMod;

@Mixin(ServerPlayerEntity.class)
public abstract class ServerPlayerEntityMixin {
    @Inject(method = "getPlayerListName", at = @At("HEAD"), cancellable = true)
    private void anti_afk$appendAfkPrefixToTabList(CallbackInfoReturnable<Text> cir) {
        AFKManager manager = AntiAfkMod.getAfkManager();
        ServerPlayerEntity player = (ServerPlayerEntity) (Object) this;
        if (manager != null && manager.isAfk(player)) {
            cir.setReturnValue(manager.getAfkListName(player));
        }
    }
}
