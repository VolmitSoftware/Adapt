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
import art.arcane.adapt.api.hud.HudStatus;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.chronos.ChronosStasis;
import art.arcane.adapt.content.adaptation.chronos.TemporalFreezeRegistry;
import art.arcane.adapt.content.adaptation.seaborrne.SeaborneHydroJet;
import art.arcane.adapt.content.adaptation.seaborrne.upgraded.Maelstrom;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.SeaborneDeclarations;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityRemoveEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.event.player.PlayerToggleSneakEvent;
import art.arcane.adapt.platform.event.world.ChunkEntitiesEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;

import java.util.Map;
import java.util.UUID;

/**
 * Seaborne leading Chronos, third ability: a jet in water, or a double tap of sneak on land, carries you out of a
 * fight and leaves a slowed, projectile-freezing Stasis sphere where you stood.
 */
public final class UndertowHour extends PairAbility<UndertowHour.Config> {
  /** What started the dash: the heading of a water jet, or a land double tap. */
  private record Start(boolean land) {
  }

  private final Map<UUID, Long> lastSneak = playerState();
  private final ChronosStasis stasis = new ChronosStasis(this, () -> new ChronosStasis.Tuning(false,
      getConfig().slownessAmplifier, 0, getConfig().effectRefreshTicks, getConfig().pulseMillis, 10, 400L, 0D, 0D, 0,
      getConfig().playerSlowAmplifier));

  public UndertowHour(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("heart_of_the_sea"));
    requires(SeaborneHydroJet.ID);
    setInterval(50);
    SeaborneKit.onJet(this, this::jet);
  }

  @Override
  public void unregister() {
    stasis.shutdown();
    super.unregister();
  }

  @Override
  public void onTick() {
    stasis.tick();
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().landDistanceByLevel, level), 0), 1);
    statLore(v, Format.f(byLevel(getConfig().radiusByLevel, level), 0), 2);
    statLore(v, Format.duration(byLevel(getConfig().durationTicksByLevel, level) * 50L, 1), 3);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(ChunkEntitiesEvent e) {
    TemporalFreezeRegistry.thaw(e);
  }

  @Handle
  public void on(PlayerQuitEvent e) {
    stasis.quit(e.player());
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityRemoveEvent e) {
    if (e.entity() instanceof ProjectileRef projectile) {
      stasis.forgetProjectile(projectile.uuid());
    }
  }

  @Handle(priority = EventPriority.MONITOR, ignoreCancelled = true)
  public void on(PlayerToggleSneakEvent e) {
    PlayerRef player = e.player();
    if (SeaborneKit.jetted(e)) {
      jet(player, player.velocity().normalize());
      return;
    }
    if (!e.isSneaking() || player.isInWater() || player.isSwimming() || getActiveLevel(player) <= 0) {
      return;
    }
    long now = System.currentTimeMillis();
    Long last = lastSneak.put(player.uuid(), now);
    if (last != null && now - last <= getConfig().doubleTapMillis) {
      lastSneak.remove(player.uuid());
      if (readyToFire(player)) {
        fire(player, null, player.location(), false, new Start(true));
      }
    }
  }

  private void jet(PlayerRef player, Vec3 heading) {
    if (getActiveLevel(player) > 0 && readyToFire(player)) {
      fire(player, null, player.location(), false, new Start(false));
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    Start start = context(Start.class);
    if (start == null || !stasis.isAccepting()) {
      return Outcome.MISSED;
    }
    PlayerRef player = use.player();
    int level = use.level();
    Config c = getConfig();
    double radius = byLevel(c.radiusByLevel, level);
    int ticks = byLevel(c.durationTicksByLevel, level);
    Loc origin = player.location();
    long now = System.currentTimeMillis();
    ChronosStasis.StasisBubble bubble = stasis.open(player, origin.add(0D, 1D, 0D), radius, now, now + ticks * 50L);
    if (bubble == null) {
      return Outcome.MISSED;
    }
    if (start.land() && !dash(player, byLevel(c.landDistanceByLevel, level))) {
      stasis.retire(bubble);
      return Outcome.MISSED;
    }
    stasis.castFx(bubble);
    HudStatus.cooldown(player, this, cooldownMillis(level));
    cue(origin.add(0D, 1D, 0D), new FxCue(SeaborneDeclarations.Cues.UNDERTOW_HOUR, FxArgs.builder()
            .number("radius", radius).integer("ticks", ticks).flag("land", start.land()).build()),
        FxPriority.COMBAT, FxKind.AESTHETIC, player, (FxEmitter fx) -> fx
            .particle(Particles.BUBBLE, 12, 0D, 0D, 0D, radius * 0.3D, 0.05D)
            .sound(Sounds.ITEM_TRIDENT_RIPTIDE_1, 0.6F, 0.8F));
    return Outcome.QUIET;
  }

  /** Spends the land charges and surges along the look; gives the charges back when the surge is refused. */
  private boolean dash(PlayerRef player, double distance) {
    int cost = getConfig().landChargeCost;
    if (!SeaborneKit.spendJet(player, cost)) {
      return false;
    }
    if (Maelstrom.surgeToward(player, player.location().direction(), distance)) {
      return true;
    }
    SeaborneKit.refundJet(player, cost);
    return false;
  }

  @ConfigDescription("Jet in water, or double tap sneak on land, to dash away and leave a field where creatures crawl and projectiles hang.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Blocks the land dash carries you at levels 1, 2 and 3.", impact = "Higher values disengage farther.")
    double[] landDistanceByLevel = {8D, 10D, 12D};
    @ConfigDoc(value = "Radius of the field in blocks at levels 1, 2 and 3.", impact = "Higher values catch more of the crowd.")
    double[] radiusByLevel = {6D, 8D, 10D};
    @ConfigDoc(value = "How long the field lasts at levels 1, 2 and 3, in ticks.", impact = "Higher values keep pursuers slowed longer.")
    int[] durationTicksByLevel = {60, 80, 100};
    @ConfigDoc(value = "Jet charges the land dash costs.", impact = "Higher values make land dashes rarer.")
    int landChargeCost = 2;
    @ConfigDoc(value = "Most time between the two sneak presses of the land double tap, in milliseconds.", impact = "Higher values make the double tap easier and likelier to fire by accident.")
    long doubleTapMillis = 350L;
    @ConfigDoc(value = "Slowness amplifier on creatures in the field; 4 leaves them a quarter of their speed.", impact = "Higher values slow creatures harder.")
    int slownessAmplifier = 4;
    @ConfigDoc(value = "Slowness amplifier on enemy players in the field; 2 leaves them about half their speed.", impact = "Higher values slow players harder; negative leaves them alone.")
    int playerSlowAmplifier = 2;
    @ConfigDoc(value = "Ticks each slowness refresh lasts.", impact = "Higher values keep the slow on longer after leaving the field.")
    int effectRefreshTicks = 40;
    @ConfigDoc(value = "Time between scans of the field for creatures and projectiles, in milliseconds, held between 200 and 500 by the Stasis Field.", impact = "Lower values catch newcomers sooner at more cost.")
    long pulseMillis = 500L;

    public Config() {
      cooldownMillisByLevel = new long[]{15_000L, 12_000L, 10_000L};
    }
  }
}
