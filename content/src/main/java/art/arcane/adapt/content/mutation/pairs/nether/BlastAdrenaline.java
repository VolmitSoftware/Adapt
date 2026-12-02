package art.arcane.adapt.content.mutation.pairs.nether;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.viewer.HudWidgets;
import art.arcane.adapt.api.viewer.ScreenFx;
import art.arcane.adapt.api.viewer.ScreenPort;
import art.arcane.adapt.content.adaptation.axe.AxeFidelity;
import art.arcane.adapt.content.adaptation.hunter.HunterAdrenaline;
import art.arcane.adapt.content.adaptation.hunter.HunterStruck;
import art.arcane.adapt.content.adaptation.nether.NetherBlastWard;
import art.arcane.adapt.content.declare.AdaptIds;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.NetherDeclarations;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Rgb;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Nether leading Hunter, third ability: a ghast fireball or explosion that hurts you fills Adrenaline as if you were
 * badly wounded until the ringing fades.
 */
public final class BlastAdrenaline extends PairAbility<BlastAdrenaline.Config> {
  private static final Rgb RUSH_TINT = new Rgb(200, 20, 20);
  private final Map<UUID, Rush> rushes = new ConcurrentHashMap<>();

  public BlastAdrenaline(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("fire_charge"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().healthFloorByLevel, level), 0), 1);
    statLore(v, Format.duration(byLevel(getConfig().rushMillisByLevel, level), 0), 2);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDamageEvent e) {
    if (!(e.entity() instanceof PlayerRef player) || e.finalDamage() <= 0D || getActiveLevel(player) <= 0) {
      return;
    }
    boolean fireball = e instanceof EntityDamageByEntityEvent byEntity && NetherKit.ghastFireball(byEntity.damager());
    if (fireball || NetherBlastWard.isExplosion(e.cause())) {
      fire(player, null, player.location(), false);
    }
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(EntityDamageByEntityEvent e) {
    if (rushes.isEmpty()) {
      return;
    }
    Adaptation.AttackContext attack = resolveAttackContext(e);
    if (attack == null) {
      return;
    }
    PlayerRef player = attack.attacker();
    Rush rush = rushes.get(player.uuid());
    if (rush == null || System.currentTimeMillis() > rush.until()) {
      rushes.remove(player.uuid());
      return;
    }
    double actual = Math.min(1D, player.health() / player.maxHealth());
    if (actual <= rush.floor()) {
      return;
    }
    double max = adrenalineDamage(player);
    double extra = HunterStruck.lowHealthBonus(max, rush.floor()) - HunterStruck.lowHealthBonus(max, actual);
    if (extra > 0D) {
      e.setDamage(e.damage() * (1D + extra));
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    rushes.remove(e.player().uuid());
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    long millis = byLevel(getConfig().rushMillisByLevel, use.level());
    rushes.put(player.uuid(), new Rush(byLevel(getConfig().healthFloorByLevel, use.level()), System.currentTimeMillis() + millis));
    int rushTicks = (int) (millis / 50L);
    ScreenPort.current().play(player, new ScreenFx(AdaptIds.ScreenEffects.SCREEN_EDGE_TINT, 0.35F, 4, Math.max(0, rushTicks - 14), 10,
        RUSH_TINT));
    AxeFidelity.cue(this, player, NetherDeclarations.Cues.ADRENALINE, FxArgs.EMPTY, FxPriority.COMBAT,
        FxKind.FUNCTIONAL, player,
        () -> fx(player.eyeLocation(), FxPriority.COMBAT, FxKind.FUNCTIONAL, player).burst(Particles.DAMAGE_INDICATOR,
        5, 0.3D));
    return Outcome.lasting(player, (int) (millis / 50L));
  }

  private double adrenalineDamage(PlayerRef player) {
    HunterAdrenaline adrenaline = PairAbility.owned(HunterAdrenaline.ID, HunterAdrenaline.class);
    if (adrenaline == null || !adrenaline.isEnabled()) {
      return getConfig().damageWithoutAdrenaline;
    }
    return adrenaline.getDamage(Math.max(1, adrenaline.getActiveLevel(player)));
  }

  private record Rush(double floor, long until) {
  }

  @ConfigDescription("Blasts that hurt you fill Adrenaline as if you were badly wounded for a few seconds.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Health share Adrenaline acts as if you were at, at levels 1, 2 and 3.", impact = "Lower values hit harder after a blast.")
    double[] healthFloorByLevel = {0.75D, 0.5D, 0.25D};
    @ConfigDoc(value = "How long the rush lasts, in milliseconds, at levels 1, 2 and 3.", impact = "Higher values keep the rush longer.")
    long[] rushMillisByLevel = {4000L, 5000L, 6000L};
    @ConfigDoc(value = "Adrenaline's top damage bonus used when you have not learned Adrenaline.", impact = "Higher values make the rush stronger without Adrenaline.")
    double damageWithoutAdrenaline = 0.2D;
  }
}
