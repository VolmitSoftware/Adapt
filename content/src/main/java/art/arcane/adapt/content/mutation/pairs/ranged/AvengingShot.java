package art.arcane.adapt.content.mutation.pairs.ranged;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.golem.GolemVitals;
import art.arcane.adapt.content.adaptation.ranged.RangedFidelity;
import art.arcane.adapt.content.adaptation.ranged.RangedPairCues;
import art.arcane.adapt.content.adaptation.ranged.ShotFilter;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.EntityRegainHealthEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Rgb;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Ranged leading Golemancy, third ability: a creature that hits one of your golems is marked for a few seconds. Your
 * arrows on it hit much harder and mend the golem it struck by a share of the damage they deal.
 */
public final class AvengingShot extends PairAbility<AvengingShot.Config> {
  private static final int GRUDGE_LIMIT = 256;
  private static final double MID = 0.5D;
  private final Map<Grudge, Mark> grudges = new ConcurrentHashMap<>();

  public AvengingShot(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("iron_sword"));
  }

  @Override
  public boolean paysOut() {
    return true;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().bonusByLevel, level), 0), 1);
    statLore(v, Format.pc(byLevel(getConfig().healShareByLevel, level), 0), 2);
    statLore(v, Format.duration(getConfig().windowTicks * 50D, 1), 3);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void struck(EntityDamageByEntityEvent e) {
    if (e.isCancelled() || !(e.entity() instanceof LivingRef golem)) {
      return;
    }
    Optional<UUID> owner = OwnedGolems.ownerOf(golem);
    LivingRef attacker = attacker(e.damager());
    if (owner.isEmpty() || attacker == null || attacker.uuid().equals(owner.get())
        || OwnedGolems.ownerOf(attacker).isPresent()) {
      return;
    }
    long now = AdaptApi.clock().tick();
    if (grudges.size() > GRUDGE_LIMIT) {
      grudges.values().removeIf((Mark mark) -> now - mark.at() > getConfig().windowTicks);
    }
    grudges.put(new Grudge(owner.get(), attacker.uuid()), new Mark(now, golem.uuid()));
    PlayerRef avenger = AdaptApi.platform().host().player(owner.get());
    if (avenger != null && getActiveLevel(avenger) > 0) {
      RangedFidelity.outline(avenger, "avenging-" + attacker.uuid(), attacker, new Rgb(200, 200, 210), getConfig().windowTicks);
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    grudges.keySet().removeIf((Grudge grudge) -> grudge.owner().equals(e.player().uuid()));
  }

  @Handle(priority = EventPriority.HIGH)
  public void avenge(EntityDamageByEntityEvent e) {
    PlayerRef player = ArrowShots.archer(e, getConfig().projectiles);
    if (player == null || getActiveLevel(player) <= 0) {
      return;
    }
    Mark mark = grudges.get(new Grudge(player.uuid(), e.entity().uuid()));
    if (mark != null) {
      fire(player, e.entity(), e.entity().location(), Mutations.farmed(player, e.entity()), new Avenge(e, mark));
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    Avenge avenge = context(Avenge.class);
    if (avenge == null || AdaptApi.clock().tick() - avenge.mark().at() > getConfig().windowTicks) {
      return Outcome.MISSED;
    }
    EntityDamageByEntityEvent e = avenge.hit();
    PlayerRef player = use.player();
    e.setDamage(e.damage() * (1D + byLevel(getConfig().bonusByLevel, use.level())));
    MobRef golem = golemOf(player, avenge.mark().golem());
    double mended = golem == null ? 0D : GolemVitals.heal(golem, e.damage() * byLevel(getConfig().healShareByLevel, use.level()),
        EntityRegainHealthEvent.Reason.MAGIC);
    FxArgs.Builder args = FxArgs.builder();
    if (golem != null && mended > 0D) {
      args.vector("golem", golem.location().add(0D, golem.height() * MID, 0D).position()).flag("mend", true);
    }
    cue(use.target(), new FxCue(RangedPairCues.AVENGING_SHOT, args.build()), FxPriority.COMBAT, FxKind.AESTHETIC, player,
        (FxEmitter emitter) -> emitter.burst(Particles.CRIT, 10, 0.4D));
    addStat(player, "ranged.avenging-shot.arrows", 1);
    return Outcome.INSTANT;
  }

  private MobRef golemOf(PlayerRef player, UUID id) {
    for (MobRef golem : OwnedGolems.near(player, getConfig().mendRangeBlocks)) {
      if (golem.uuid().equals(id)) {
        return golem;
      }
    }
    return null;
  }

  private static LivingRef attacker(EntityRef damager) {
    if (damager instanceof ProjectileRef projectile) {
      return projectile.shooter() instanceof LivingRef shooter ? shooter : null;
    }
    return damager instanceof LivingRef living ? living : null;
  }

  private record Grudge(UUID owner, UUID attacker) {
  }

  private record Mark(long at, UUID golem) {
  }

  private record Avenge(EntityDamageByEntityEvent hit, Mark mark) {
  }

  @ConfigDescription("Arrows on a creature that hit one of your golems in the last few seconds hit much harder and mend the golem it struck.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = ShotFilter.PROJECTILES_DOC, impact = ShotFilter.PROJECTILES_IMPACT)
    List<String> projectiles = new ArrayList<>(ShotFilter.ARROWS_AND_TRIDENTS);
    @ConfigDoc(value = "Ticks after a creature hits one of your golems in which your arrows on it are avenging.", impact = "Higher values keep the mark longer.")
    int windowTicks = 100;
    @ConfigDoc(value = "Extra damage of an avenging arrow at levels 1, 2 and 3.", impact = "Higher values make avenging arrows hit harder.")
    double[] bonusByLevel = {0.5D, 0.75D, 1D};
    @ConfigDoc(value = "Share of the damage an avenging arrow deals that mends the golem struck, at levels 1, 2 and 3.", impact = "Higher values mend golems faster.")
    double[] healShareByLevel = {0.2D, 0.3D, 0.4D};
    @ConfigDoc(value = "Blocks from you within which the struck golem is mended.", impact = "Higher values mend golems that wandered farther off.")
    double mendRangeBlocks = 48D;
  }
}
