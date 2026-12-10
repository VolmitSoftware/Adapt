package art.arcane.adapt.bukkit.brain.server;

import art.arcane.adapt.bukkit.brain.BrainTargets;
import net.minecraft.world.entity.ai.Brain;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.ai.memory.MemoryStatus;
import org.bukkit.craftbukkit.entity.CraftLivingEntity;
import org.bukkit.craftbukkit.entity.CraftMob;
import org.bukkit.craftbukkit.event.CraftEventFactory;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Mob;
import org.bukkit.event.entity.EntityTargetEvent;
import org.bukkit.event.entity.EntityTargetLivingEntityEvent;

public final class ServerBrainTargets implements BrainTargets {
  @Override
  public void setTarget(Mob mob, LivingEntity target) {
    if (!(mob instanceof CraftMob craft)) {
      mob.setTarget(target);
      return;
    }
    net.minecraft.world.entity.Mob handle = craft.getHandle();
    Brain<?> brain = handle.getBrain();
    if (!brain.checkMemory(MemoryModuleType.ATTACK_TARGET, MemoryStatus.REGISTERED)) {
      mob.setTarget(target);
      return;
    }
    net.minecraft.world.entity.LivingEntity wanted = target instanceof CraftLivingEntity living ? living.getHandle() : null;
    if (brain.getMemory(MemoryModuleType.ATTACK_TARGET).orElse(null) == wanted) {
      return;
    }
    // The Bukkit setTarget posts no target event. The brain's own picks post one, so this write does too and a
    // protection plugin can veto it.
    EntityTargetLivingEntityEvent event = CraftEventFactory.callEntityTargetLivingEvent(handle, wanted,
        wanted == null ? EntityTargetEvent.TargetReason.FORGOT_TARGET : EntityTargetEvent.TargetReason.CUSTOM);
    if (event.isCancelled()) {
      return;
    }
    net.minecraft.world.entity.LivingEntity chosen = event.getTarget() instanceof CraftLivingEntity living ? living.getHandle() : null;
    if (chosen == null) {
      brain.eraseMemory(MemoryModuleType.ATTACK_TARGET);
    } else {
      brain.setMemory(MemoryModuleType.ATTACK_TARGET, chosen);
      brain.eraseMemory(MemoryModuleType.CANT_REACH_WALK_TARGET_SINCE);
    }
    handle.setTarget(chosen, null);
  }
}
