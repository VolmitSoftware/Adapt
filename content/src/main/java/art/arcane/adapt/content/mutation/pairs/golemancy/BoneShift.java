package art.arcane.adapt.content.mutation.pairs.golemancy;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.tragoul.TragoulSkeletalServant;
import art.arcane.adapt.content.golem.GolemHandle;
import art.arcane.adapt.content.golem.GolemancyRuntime;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.GolemancyDeclarations;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDeathEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;

import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Golemancy leading Trag'oul, second ability: when one of your golems falls, a skeletal servant climbs out of the
 * wreck and takes over its shift, fighting there for a while. It counts toward your servant cap.
 */
public final class BoneShift extends PairAbility<BoneShift.Config> {
  private final Map<UUID, PlayerRef> fallen = new ConcurrentHashMap<>();

  public BoneShift(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("wither_skeleton_skull"));
    requires(TragoulSkeletalServant.ID);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.duration(byLevel(getConfig().shiftTicksByLevel, level) * 50D, 0), 1);
  }

  /** Notes the owner while the golem is still indexed: the golem registry retires its handle at HIGHEST. */
  @Handle(priority = EventPriority.HIGH)
  public void fell(EntityDeathEvent e) {
    Optional<GolemHandle> golem = GolemancyRuntime.handle(e.entity());
    PlayerRef owner = golem.map(Golems::owner).orElse(null);
    if (owner != null && getActiveLevel(owner) > 0) {
      fallen.put(e.entity().uuid(), owner);
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDeathEvent e) {
    PlayerRef owner = fallen.remove(e.entity().uuid());
    if (owner == null || e.platformCancelled() || !owner.isOnline() || getActiveLevel(owner) <= 0
        || Golems.level(TragoulSkeletalServant.ID, owner) <= 0) {
      return;
    }
    Loc at = e.entity().location();
    double reach = getConfig().ownerReach;
    if (at.sameWorld(owner.location()) && at.distanceSquared(owner.location()) <= reach * reach) {
      fire(owner, null, at, false);
    }
  }

  @Override
  public void unregister() {
    fallen.clear();
    super.unregister();
  }

  @Override
  public Outcome run(BlockUse use) {
    TragoulSkeletalServant servants = PairAbility.owned(TragoulSkeletalServant.ID, TragoulSkeletalServant.class);
    PlayerRef owner = use.player();
    if (servants == null || use.at() == null) {
      return Outcome.MISSED;
    }
    int ticks = (int) byLevel(getConfig().shiftTicksByLevel, use.level());
    MobRef servant = servants.raise(owner, use.at(), Math.max(1, Golems.level(TragoulSkeletalServant.ID, owner)), ticks);
    if (servant != null) {
      cue(use.at(), FxCue.of(GolemancyDeclarations.CUE_ANIMUS_CRACK), FxPriority.GAMEPLAY, FxKind.AESTHETIC, owner, (FxEmitter emitter) -> emitter.particle(Particles.SOUL, 6, 0D, 0.3D, 0D, 0.25D, 0.05D).chord(Sounds.BLOCK_BONE_BLOCK_BREAK, 0.7F, 0.7F, Sounds.PARTICLE_SOUL_ESCAPE, 0.8F, 1.0F));
    }
    return servant == null ? Outcome.MISSED : Outcome.lasting(servant, ticks);
  }

  @ConfigDescription("A skeletal servant climbs out of each golem of yours that falls and fights on for a while.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "How long the servant fights at levels 1, 2 and 3, in ticks.", impact = "Higher values keep it on its shift longer.")
    long[] shiftTicksByLevel = {400L, 800L, 1200L};
    @ConfigDoc(value = "Farthest you can be from the fallen golem for a servant to rise, in blocks.", impact = "Higher values cover golems working farther away.")
    double ownerReach = 64D;
  }
}
