package art.arcane.adapt.content.mutation.pairs.agility;

import art.arcane.adapt.api.mob.AccentPort;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.value.Id;

/**
 * Agility leading Golemancy, third ability: landing on one of your own golems ends the fall there; you take no fall
 * damage and the golem takes a small part of it.
 */
public final class GolemCatch extends PairAbility<GolemCatch.Config> {
  private static final Id CUE = Id.adapt("agility/golem_catch");
  public GolemCatch(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("copper_block"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().maxFallByLevel, level), 0), 1);
    statLore(v, Format.pc(byLevel(getConfig().golemShareByLevel, level), 0), 2);
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(EntityDamageEvent e) {
    if (e.cause() != DamageCause.FALL || !(e.entity() instanceof PlayerRef player) || e.damage() <= 0D) {
      return;
    }
    int level = getActiveLevel(player);
    if (level <= 0 || player.fallDistance() > byLevel(getConfig().maxFallByLevel, level)) {
      return;
    }
    MobRef golem = OwnedGolems.nearest(player, getConfig().catchBlocks, null);
    if (golem != null && below(player, golem)) {
      fire(player, golem, golem.location(), false, e);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    EntityDamageEvent e = context(EntityDamageEvent.class);
    if (e == null || !(use.target() instanceof MobRef golem)) {
      return Outcome.MISSED;
    }
    double share = e.damage() * byLevel(getConfig().golemShareByLevel, use.level());
    e.setCancelled(true);
    if (share > 0D) {
      golem.damage(share, Id.minecraft("generic"));
    }
    AccentPort.current().play(golem, AccentPort.Accent.ARMS_RAISED);
    cue(golem.location().add(0D, golem.height(), 0D), new FxCue(CUE, FxArgs.builder().id("ability", getId()).entity("golem", golem.uuid()).number("weight", Math.min(1D, share / 10D)).build()), FxPriority.GAMEPLAY, FxKind.AESTHETIC, use.player(), (FxEmitter fx) -> fx
        .burst(Particles.CLOUD, 6, 0.4D)
        .sound(Sounds.ENTITY_IRON_GOLEM_STEP, 0.8F, 0.8F));
    return Outcome.INSTANT;
  }

  /**
   * Whether the player came down on the golem. Players pass through mobs, so a fall onto a golem ends on the floor at
   * its feet: any height from its feet to {@code catchBlocks} over its head counts.
   */
  private boolean below(PlayerRef player, MobRef golem) {
    double base = golem.location().y();
    double top = base + golem.height();
    double feet = player.location().y();
    double dx = player.location().x() - golem.location().x();
    double dz = player.location().z() - golem.location().z();
    double half = (golem.width() / 2D) + 0.3D;
    return Math.abs(dx) <= half && Math.abs(dz) <= half && feet >= base - 0.5D && feet <= top + getConfig().catchBlocks;
  }

  @ConfigDescription("Landing on your own golem ends the fall there, the golem taking a small share.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Longest fall a golem catches at levels 1, 2 and 3, in blocks.", impact = "Higher values catch longer drops.")
    double[] maxFallByLevel = {10D, 20D, 30D};
    @ConfigDoc(value = "Share of the fall damage the golem takes at levels 1, 2 and 3.", impact = "Lower values spare your golem.")
    double[] golemShareByLevel = {0.3D, 0.2D, 0.1D};
    @ConfigDoc(value = "How far above the golem's head you can be and still be caught, in blocks.", impact = "Higher values catch you from higher up.")
    double catchBlocks = 3D;
  }
}
