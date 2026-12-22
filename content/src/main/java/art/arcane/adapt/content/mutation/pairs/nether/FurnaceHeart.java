package art.arcane.adapt.content.mutation.pairs.nether;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.platform.data.DataCodecs;
import art.arcane.adapt.platform.data.DataKey;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.hud.HudStatus;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.NetherDeclarations;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;

import java.util.EnumSet;
import java.util.Set;

/**
 * Nether leading Golemancy, third ability: a golem that would die burns instead. The hit that would kill it is
 * cancelled, it erupts in fire and stands again with part of its health. Each golem can do this once per cooldown, kept
 * in its own data so a restart does not reset it.
 */
public final class FurnaceHeart extends PairAbility<FurnaceHeart.Config> {
  static final DataKey<Long> LAST_SAVE = DataKey.adapt("furnace_heart_save", DataCodecs.LONG);
  private static final Set<DamageCause> UNSAVABLE = EnumSet.of(DamageCause.KILL, DamageCause.VOID, DamageCause.SUICIDE,
      DamageCause.WORLD_BORDER);

  public FurnaceHeart(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("blast_furnace"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().damageByLevel, level), 0), 1);
    statLore(v, Format.pc(byLevel(getConfig().healthShareByLevel, level), 0), 2);
    statLore(v, Format.duration(byLevel(getConfig().golemCooldownMillisByLevel, level), 0), 3);
    statLore(v, Format.f(getConfig().radius, 0), 4);
  }

  @Override
  public boolean quietVoice() {
    return true;
  }

  @Handle(priority = EventPriority.HIGHEST)
  public void on(EntityDamageEvent e) {
    if (e.isCancelled() || !(e.entity() instanceof LivingRef golem) || golem instanceof PlayerRef
        || UNSAVABLE.contains(e.cause()) || e.finalDamage() < golem.health()) {
      return;
    }
    PlayerRef owner = NetherKit.golemOwner(golem);
    int level = owner == null ? 0 : getActiveLevel(owner);
    if (level > 0 && ready(golem, level)) {
      fire(owner, null, golem.location(), false, e);
    }
  }

  private boolean ready(LivingRef golem, int level) {
    Long last = golem.data().get(LAST_SAVE);
    return last == null || System.currentTimeMillis() - last >= byLevel(getConfig().golemCooldownMillisByLevel, level);
  }

  @Override
  public Outcome run(BlockUse use) {
    EntityDamageEvent hit = context(EntityDamageEvent.class);
    if (hit == null || !(hit.entity() instanceof LivingRef golem)) {
      return Outcome.MISSED;
    }
    PlayerRef owner = use.player();
    int level = use.level();
    Config c = getConfig();
    hit.setCancelled(true);
    golem.setHealth(Math.min(golem.maxHealth(), Math.max(1D, golem.maxHealth() * byLevel(c.healthShareByLevel, level))));
    golem.data().set(LAST_SAVE, System.currentTimeMillis());
    Loc at = golem.location();
    NetherKit.blast(this, owner, at, c.radius, byLevel(c.damageByLevel, level), c.edgeShare, c.searTicks, c.knockback,
        c.playerShare, (LivingRef victim) -> victim instanceof PlayerRef || victim.has(EntityTrait.ENEMY));
    HudStatus.cooldown(owner, this, byLevel(c.golemCooldownMillisByLevel, level));
    cue(at, new FxCue(NetherDeclarations.Cues.FURNACE_HEART, FxArgs.builder().number("radius", c.radius).build()),
        FxPriority.COMBAT, FxKind.AESTHETIC, owner, (FxEmitter fallback) -> fallback
            .burst(Particles.FLAME, 24, 0.9D)
            .burst(Particles.SMOKE, 10, 0.6D)
            .sound(Id.minecraft("entity.iron_golem.damage"), 0.8F, 0.7F)
            .sound(Id.minecraft("entity.blaze.shoot"), 0.8F, 0.8F));
    return Outcome.QUIET;
  }

  @ConfigDescription("A golem that would die erupts in fire and stands again, once per cooldown each.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Damage at the centre of the eruption, at levels 1, 2 and 3.", impact = "Higher values punish what killed the golem harder.")
    double[] damageByLevel = {6D, 8D, 10D};
    @ConfigDoc(value = "Share of its health the golem returns with, at levels 1, 2 and 3.", impact = "Higher values leave the golem sturdier.")
    double[] healthShareByLevel = {0.25D, 0.35D, 0.5D};
    @ConfigDoc(value = "Milliseconds before the same golem can be saved again, at levels 1, 2 and 3.", impact = "Lower values save a golem more often.")
    long[] golemCooldownMillisByLevel = {300000L, 240000L, 180000L};
    @ConfigDoc(value = "Radius of the eruption in blocks.", impact = "Higher values burn more around the golem.")
    double radius = 4D;
    @ConfigDoc(value = "Share of the eruption's damage left at its edge.", impact = "Higher values hit the rim harder.")
    double edgeShare = 0.5D;
    @ConfigDoc(value = "Ticks the eruption sears what it hits.", impact = "Higher values burn for longer.")
    int searTicks = 60;
    @ConfigDoc(value = "How hard the eruption throws creatures back.", impact = "Higher values push further.")
    double knockback = 0.6D;
    @ConfigDoc(value = "Share of the damage a player takes from the eruption.", impact = "Lower values spare players more.")
    double playerShare = 0.5D;
  }
}
