package art.arcane.adapt.content.mutation.pairs.golemancy;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.world.ShockPort;
import art.arcane.adapt.api.world.ShockSpec;
import art.arcane.adapt.content.golem.GolemBody;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;

/** Golemancy leading Excavation, second ability: an iron golem's slam heaves the ground, throwing the mob up and slowing it. */
public final class GolemStomp extends PairAbility<GolemStomp.Config> {
  /** The throw lands on the target's next tick: the server knocks a struck mob back right after the damage event. */
  private static final long THROW_DELAY_TICKS = 1L;
  private static final Id SLOWNESS = Id.minecraft("slowness");
  private final Golems.Cooldowns golems = new Golems.Cooldowns();

  public GolemStomp(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("rooted_dirt"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.duration(byLevel(getConfig().slowMillisByLevel, level), 0), 1);
    statLore(v, Format.duration(byLevel(getConfig().golemCooldownMillisByLevel, level), 0), 2);
  }

  @Override
  public void unregister() {
    golems.clear();
    super.unregister();
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDamageByEntityEvent e) {
    Golems.Hit hit = Golems.hit(e, true);
    if (hit == null || hit.golem().body() != GolemBody.IRON || hit.other() instanceof PlayerRef
        || getActiveLevel(hit.owner()) <= 0 || !golems.ready(hit.golem().id(), System.currentTimeMillis())) {
      return;
    }
    fire(hit.owner(), hit.other(), hit.other().location(), false, hit);
  }

  @Override
  public Outcome run(BlockUse use) {
    Golems.Hit hit = context(Golems.Hit.class);
    LivingRef mob = use.target();
    if (hit == null || mob == null || !canPVE(use.player(), mob)) {
      return Outcome.MISSED;
    }
    golems.start(hit.golem().id(), System.currentTimeMillis(), byLevel(getConfig().golemCooldownMillisByLevel, use.level()));
    int ticks = (int) Math.max(1L, byLevel(getConfig().slowMillisByLevel, use.level()) / 50L);
    double lift = getConfig().lift;
    AdaptApi.scheduler().runEntity(mob, () -> {
      Vec3 velocity = mob.velocity();
      mob.setVelocity(new Vec3(velocity.x(), Math.max(velocity.y(), lift), velocity.z()));
      mob.addEffect(EffectInstance.of(SLOWNESS, ticks, getConfig().slowAmplifier));
    }, THROW_DELAY_TICKS);
    if (!ShockPort.current().shock(mob.location(), new ShockSpec(1.5D, lift, 6, use.player()))) {
      fx(mob.location(), FxPriority.COMBAT, FxKind.AESTHETIC, use.player()).burst(Particles.POOF, 8, 0.5D);
    }
    return Outcome.INSTANT;
  }

  @ConfigDescription("When your iron golems slam a mob, the ground heaves: the mob is thrown up and slowed.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "How long the slammed mob is slowed at levels 1, 2 and 3, in milliseconds.", impact = "Higher values keep mobs slow for longer.")
    long[] slowMillisByLevel = {1_000L, 2_000L, 3_000L};
    @ConfigDoc(value = "Time each golem waits between two stomps at levels 1, 2 and 3, in milliseconds.", impact = "Lower values let golems stomp more often.")
    long[] golemCooldownMillisByLevel = {8_000L, 6_000L, 4_000L};
    @ConfigDoc(value = "Upward speed given to the slammed mob.", impact = "Higher values throw mobs higher.")
    double lift = 0.6D;
    @ConfigDoc(value = "Slowness amplifier; 0 is Slowness I.", impact = "Higher values slow harder.")
    int slowAmplifier = 1;
  }
}
