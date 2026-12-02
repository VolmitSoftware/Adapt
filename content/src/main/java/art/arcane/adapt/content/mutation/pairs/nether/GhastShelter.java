package art.arcane.adapt.content.mutation.pairs.nether;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.nether.NetherBlastWard;
import art.arcane.adapt.content.fx.Looks;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.NetherDeclarations;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.value.Vec3;
import org.jetbrains.annotations.Nullable;

/**
 * Nether leading Blocking, second ability: while you block, Ghast Ward also covers the players sheltering behind you,
 * at part of its strength.
 */
public final class GhastShelter extends PairAbility<GhastShelter.Config> {
  public GhastShelter(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("shield"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().wardShareByLevel, level), 0), 1);
    statLore(v, Format.f(byLevel(getConfig().rangeByLevel, level), 0), 2);
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(EntityDamageEvent e) {
    if (e.isCancelled() || !(e.entity() instanceof PlayerRef sheltered) || e.damage() <= 0D) {
      return;
    }
    boolean fireball = e instanceof EntityDamageByEntityEvent byEntity && NetherKit.ghastFireball(byEntity.damager());
    if (!fireball && !NetherBlastWard.isExplosion(e.cause())) {
      return;
    }
    PlayerRef blocker = blocker(sheltered);
    if (blocker != null) {
      fire(blocker, sheltered, sheltered.location(), false, e);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    EntityDamageEvent e = context(EntityDamageEvent.class);
    if (e == null) {
      return Outcome.MISSED;
    }
    boolean fireball = e instanceof EntityDamageByEntityEvent byEntity && NetherKit.ghastFireball(byEntity.damager());
    double ward = fireball ? NetherKit.wardFireball(use.player()) : NetherKit.wardExplosion(use.player());
    double cut = ward * byLevel(getConfig().wardShareByLevel, use.level());
    if (cut <= 0D) {
      return Outcome.MISSED;
    }
    e.setDamage(e.damage() * (1D - cut));
    cue(e.entity().location().add(0D, 1D, 0D), new FxCue(NetherDeclarations.Cues.SOUL_DOME, FxArgs.builder()
            .number("reduction", cut).entity("shield", use.player().uuid()).build()), FxPriority.COMBAT,
        FxKind.AESTHETIC, use.player(), (FxEmitter fx) -> Looks.shellRig(this, e.entity().location().add(0D, 1D, 0D), 1D, true, 10,
            new Rgb(70, 210, 220), FxKind.AESTHETIC, use.player()));

    return Outcome.INSTANT;
  }

  /** The nearest blocking player with this ability whose back {@code sheltered} stands behind, within range. */
  private @Nullable PlayerRef blocker(PlayerRef sheltered) {
    double reach = getConfig().rangeByLevel[getConfig().rangeByLevel.length - 1];
    for (EntityRef nearby : sheltered.nearbyEntities(reach, reach, reach)) {
      if (!(nearby instanceof PlayerRef blocker) || blocker.uuid().equals(sheltered.uuid()) || !blocker.isBlocking()) {
        continue;
      }
      int level = getActiveLevel(blocker);
      if (level > 0 && NetherKit.within(blocker, sheltered, byLevel(getConfig().rangeByLevel, level))
          && behind(blocker, sheltered)) {
        return blocker;
      }
    }
    return null;
  }

  static boolean behind(PlayerRef blocker, EntityRef sheltered) {
    Vec3 look = blocker.location().direction().withY(0D);
    Vec3 toSheltered = sheltered.location().position().subtract(blocker.location().position()).withY(0D);
    return look.lengthSquared() > 0D && look.dot(toSheltered) < 0D;
  }

  @ConfigDescription("While you block, Ghast Ward also covers the players behind you.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Share of your Ghast Ward the players behind you get, at levels 1, 2 and 3.", impact = "Higher values protect them more.")
    double[] wardShareByLevel = {0.5D, 0.75D, 1D};
    @ConfigDoc(value = "How far behind you the cover reaches, in blocks, at levels 1, 2 and 3.", impact = "Higher values shelter players further back.")
    double[] rangeByLevel = {4D, 6D, 8D};
  }
}
