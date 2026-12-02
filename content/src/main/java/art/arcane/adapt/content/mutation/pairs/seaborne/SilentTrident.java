package art.arcane.adapt.content.mutation.pairs.seaborne;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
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
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.SeaborneDeclarations;
import art.arcane.adapt.platform.data.DataCodecs;
import art.arcane.adapt.platform.data.DataKey;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.ProjectileLaunchEvent;
import art.arcane.adapt.platform.value.Id;

/** Seaborne leading Stealth, third ability: a trident thrown while undetected lands as an Assassinate hit. */
public final class SilentTrident extends PairAbility<SilentTrident.Config> {
  private static final DataKey<Byte> UNSEEN = DataKey.adapt("seaborne_silent_trident", DataCodecs.BYTE);

  public SilentTrident(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("gray_dye"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, "+" + Format.pc(getConfig().assassinateBonus * byLevel(getConfig().shareByLevel, level), 0), 1);
  }

  @Handle(priority = EventPriority.MONITOR, ignoreCancelled = true)
  public void on(ProjectileLaunchEvent e) {
    ProjectileRef trident = e.projectile();
    PlayerRef player = SeaborneKit.thrower(trident);
    if (player != null && getActiveLevel(player) > 0 && undetected(player)) {
      trident.data().set(UNSEEN, (byte) 1);
    }
  }

  @Handle(priority = EventPriority.HIGH, ignoreCancelled = true)
  public void on(EntityDamageByEntityEvent e) {
    PlayerRef player = SeaborneKit.thrower(e.damager());
    if (player == null || !((ProjectileRef) e.damager()).data().has(UNSEEN) || !(e.entity() instanceof LivingRef target)
        || getActiveLevel(player) <= 0 || !canDamageTarget(player, target)
        || (target instanceof MobRef mob && mob.target() != null && mob.target().uuid().equals(player.uuid()))) {
      return;
    }
    fire(player, target, target.location(), false, e);
  }

  @Override
  public Outcome run(BlockUse use) {
    EntityDamageByEntityEvent e = context(EntityDamageByEntityEvent.class);
    LivingRef target = use.target();
    if (e == null || target == null || !(e.damager() instanceof ProjectileRef trident)) {
      return Outcome.MISSED;
    }
    trident.data().remove(UNSEEN);
    e.setDamage(e.damage() * (1D + getConfig().assassinateBonus * byLevel(getConfig().shareByLevel, use.level())));
    cue(target.location().add(0D, target.height() * 0.6D, 0D),
        new FxCue(SeaborneDeclarations.Cues.INK_TRAIL, FxArgs.EMPTY), FxPriority.COMBAT, FxKind.AESTHETIC, use.player(),
        (FxEmitter fallback) -> fallback
        .particle(Particles.SQUID_INK, 10, 0D, 0D, 0D, 0.3D, 0.05D)
        .sound(Sounds.ENTITY_PLAYER_ATTACK_CRIT, 0.8F, 0.7F));
    return Outcome.INSTANT;
  }

  private boolean undetected(PlayerRef player) {
    if (!player.isSneaking() && !player.isInvisible()) {
      return false;
    }
    for (LivingRef nearby : SeaborneKit.around(player, player.location(), getConfig().watchRadius)) {
      if (nearby instanceof MobRef mob && mob.target() != null && mob.target().uuid().equals(player.uuid())) {
        return false;
      }
    }
    return true;
  }

  @ConfigDescription("A trident thrown while sneaking or invisible, with no mob hunting you, strikes as an Assassinate hit.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Extra damage of a full Assassinate hit, as a share of the hit.", impact = "Higher values make unseen throws hit harder.")
    double assassinateBonus = 1D;
    @ConfigDoc(value = "Share of the Assassinate bonus a silent throw deals at levels 1, 2 and 3.", impact = "Higher values make unseen throws hit harder.")
    double[] shareByLevel = {0.5D, 0.75D, 1D};
    @ConfigDoc(value = "Radius in blocks checked for mobs hunting you when you throw.", impact = "Higher values make it harder to throw unseen.")
    double watchRadius = 16D;

    public Config() {
      cooldownMillisByLevel = new long[]{15_000L, 12_000L, 10_000L};
    }
  }
}
