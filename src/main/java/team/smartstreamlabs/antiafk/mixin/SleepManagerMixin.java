package team.smartstreamlabs.antiafk.mixin;

import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.SleepManager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Overwrite;
import org.spongepowered.asm.mixin.Shadow;
import team.smartstreamlabs.antiafk.AFKManager;
import team.smartstreamlabs.antiafk.AntiAfkMod;

import java.util.List;

@Mixin(SleepManager.class)
public abstract class SleepManagerMixin {
    @Shadow
    private int total;

    @Shadow
    private int sleeping;

    /**
     * Recomputes sleep totals while skipping AFK players when enabled.
     */
    @Overwrite
    public boolean update(List<ServerPlayerEntity> players) {
        int previousSleeping = this.sleeping;
        int previousTotal = this.total;
        this.total = 0;
        this.sleeping = 0;

        AFKManager afkManager = AntiAfkMod.getAfkManager();

        for (ServerPlayerEntity player : players) {
            if (player.isSpectator()) {
                continue;
            }

            if (afkManager != null && afkManager.shouldExcludeFromSleep(player)) {
                continue;
            }

            this.total++;
            if (player.isSleeping()) {
                this.sleeping++;
            }
        }

        return (previousTotal != this.total || previousSleeping != this.sleeping) && (previousSleeping > 0 || this.sleeping > 0);
    }
}
