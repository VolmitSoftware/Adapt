package art.arcane.adapt.content.mutation.pairs.tragoul;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.tragoul.TragoulCues;
import art.arcane.adapt.content.adaptation.tragoul.TragoulDrain;
import art.arcane.adapt.content.adaptation.tragoul.TragoulHealing;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.TragOulDeclarations;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.platform.world.WorldRef;
import org.jetbrains.annotations.Nullable;

/**
 * TragOul leading Architect, second ability: when Will of Pain drains an attacker, it also drains the mobs hunting
 * you from the far side of blocks a player placed, out to a few blocks past your walls.
 */
public final class SeepingPain extends PairAbility<SeepingPain.Config> {
  private static final double STEP = 0.5D;

  private final OverflowHealWindow window = new OverflowHealWindow();
  private final TragoulDrain drain = new TragoulDrain(this, (PlayerRef player, double healed) -> {
  });

  public SeepingPain(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("cracked_stone_bricks"));
    requires(TragoulHealing.ID);
  }

  @Override
  public boolean paysOut() {
    return true;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().extraReachByLevel, level), 0), 1);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDamageEvent e) {
    if (!(e.entity() instanceof PlayerRef player) || getActiveLevel(player) <= 0
        || OverflowHeal.attacker(e, player) == null || OverflowHeal.drain(player) <= 0D) {
      return;
    }
    LivingRef attacker = OverflowHeal.attacker(e, player);
    if (window.open(player.uuid())) {
      seep(player, attacker, getActiveLevel(player));
      return;
    }
    fire(player, null, player.location(), false, e);
  }

  @Override
  public Outcome run(BlockUse use) {
    EntityDamageEvent e = context(EntityDamageEvent.class);
    PlayerRef player = use.player();
    if (e == null || seep(player, OverflowHeal.attacker(e, player), use.level()) <= 0) {
      return Outcome.MISSED;
    }
    window.start(player.uuid(), getConfig().quietTicks);
    return Outcome.lasting(player, getConfig().quietTicks);
  }

  @Override
  public void unregister() {
    drain.stop();
    window.clear();
    super.unregister();
  }

  /** Drains each mob hunting the player from behind a placed wall; the number drained. */
  int seep(PlayerRef player, LivingRef attacker, int level) {
    double reach = getConfig().baseReach + byLevel(getConfig().extraReachByLevel, level);
    double amount = OverflowHeal.drain(player);
    int drained = 0;
    for (EntityRef entity : player.nearbyEntities(reach, reach, reach)) {
      if (drained >= getConfig().maxMobs) {
        break;
      }
      if (!(entity instanceof MobRef mob) || mob.isDead() || (attacker != null && mob.uuid().equals(attacker.uuid()))
          || mob.target() == null || !player.uuid().equals(mob.target().uuid()) || Mutations.farmed(player, mob)
          || !walled(player.eyeLocation(), mob.location().add(0D, mob.height() / 2D, 0D))) {
        continue;
      }
      if (drain.drain(player, mob, amount)) {
        stain(player, mob);
        drained++;
      }
    }
    return drained;
  }

  private void stain(PlayerRef player, MobRef mob) {
    Loc face = wall(player.eyeLocation(), mob.location().add(0D, mob.height() / 2D, 0D));
    if (face != null) {
      TragoulCues.play(this, face, TragOulDeclarations.CUE_SEEP_STAIN, FxArgs.EMPTY, FxPriority.TRAIL, player,
          (FxEmitter ignored) -> {
          });
    }
  }

  /** Whether a solid block a player placed stands on the straight line between the two points. */
  static boolean walled(Loc from, Loc to) {
    return wall(from, to) != null;
  }

  /** Where the straight line first enters a solid block a player placed, or null when none stands on it. */
  static @Nullable Loc wall(Loc from, Loc to) {
    WorldRef world = from.world();
    double dx = to.x() - from.x();
    double dy = to.y() - from.y();
    double dz = to.z() - from.z();
    double length = Math.sqrt((dx * dx) + (dy * dy) + (dz * dz));
    int steps = (int) Math.ceil(length / STEP);
    for (int step = 1; step < steps; step++) {
      double t = step / (double) steps;
      BlockRef block = world.blockAt((int) Math.floor(from.x() + (dx * t)), (int) Math.floor(from.y() + (dy * t)),
          (int) Math.floor(from.z() + (dz * t)));
      if (block.isSolid() && Mutations.farmed(block)) {
        return from.add(dx * t, dy * t, dz * t);
      }
    }
    return null;
  }

  @ConfigDescription("Will of Pain also drains mobs hunting you from behind blocks a player placed.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Blocks around you mobs are searched for before the extra reach.", impact = "Higher values drain mobs farther off.")
    double baseReach = 6D;
    @ConfigDoc(value = "Blocks of reach added past your walls at levels 1, 2 and 3.", impact = "Higher values drain mobs farther behind the wall.")
    double[] extraReachByLevel = {2D, 4D, 6D};
    @ConfigDoc(value = "Most mobs drained through walls on one hit.", impact = "Lower values cap work in large crowds.")
    int maxMobs = 4;
    @ConfigDoc(value = "Ticks after a drain through a wall in which further drains play no new cue.", impact = "Higher values keep a long fight quieter.")
    int quietTicks = 60;
  }
}
