package art.arcane.adapt.content.mutation.pairs.seaborne;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.hud.HudStatus;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.content.adaptation.seaborrne.SeaborneStormStrike;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.axes.SmashLanding;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.PlayerMoveEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.event.player.PlayerToggleSneakEvent;
import art.arcane.adapt.platform.value.Id;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;


/** Seaborne leading Axes, second ability: an Axe Ground Smash while wet calls Storm Strike lightning on mobs it throws. */
public final class StormSlam extends PairAbility<StormSlam.Config> {
  private final SmashLanding landing = new SmashLanding(this);
  private final Map<UUID, Long> stormReadyAt = new ConcurrentHashMap<>();

  public StormSlam(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("lightning_rod"));
    requires(SeaborneStormStrike.ID);
  }

  @Override
  protected void onRuntimeActivated() {
    landing.listen();
  }

  @Override
  public void unregister() {
    landing.close();
    stormReadyAt.clear();
    super.unregister();
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, byLevel(getConfig().mobsByLevel, level), 1);
  }

  @Handle(priority = EventPriority.HIGHEST)
  public void on(PlayerToggleSneakEvent e) {
    landing.sneak(e, getActiveLevel(e.player()));
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerMoveEvent e) {
    PlayerRef player = e.player();
    SmashLanding.Smash smash = landing.lands(e, getActiveLevel(player));
    if (smash == null) {
      return;
    }
    landing.smash(player, player.location(), smash);
    long now = System.currentTimeMillis();
    if (SeaborneKit.wet(player) && SeaborneKit.stormLevel(player) > 0 && fire(player, null, player.location(), false)) {
      stormReadyAt.put(player.uuid(), now + cooldownMillis(getActiveLevel(player)));
    }
    long storm = stormReadyAt.getOrDefault(player.uuid(), 0L) - now;
    HudStatus.cooldown(player, this, Math.max(storm, smash.cooldownMillis()));
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    landing.forget(e.player().uuid());
    stormReadyAt.remove(e.player().uuid());
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    double damage = SeaborneKit.stormDamage(player);
    int most = byLevel(getConfig().mobsByLevel, use.level());
    int struck = 0;
    for (LivingRef mob : SeaborneKit.around(player, player.location(), getConfig().radius)) {
      if (struck >= most) {
        break;
      }
      if (mob instanceof PlayerRef || !SeaborneKit.strikeable(player, mob) || !canDamageTarget(player, mob)) {
        continue;
      }
      SeaborneKit.bolt(player, mob, damage);
      struck++;
    }
    if (struck == 0) {
      return Outcome.MISSED;
    }
    if (SeaborneKit.shock(player.location(), getConfig().radius, 0.4D, player)) {
      return Outcome.INSTANT;
    }
    fx(player.location(), FxPriority.COMBAT, FxKind.AESTHETIC, player)
        .burst(Particles.ELECTRIC_SPARK, 16, 1.5D)
        .sound(Sounds.ENTITY_LIGHTNING_BOLT_IMPACT, 0.8F, 1.2F);
    return Outcome.INSTANT;
  }

  @ConfigDescription("An Axe Ground Smash in rain or water calls Storm Strike lightning on some of the mobs it throws.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Mobs struck by lightning per smash at levels 1, 2 and 3.", impact = "Higher values strike more of a crowd.")
    int[] mobsByLevel = {1, 2, 3};
    @ConfigDoc(value = "Radius around you the smash throws mobs in, in blocks.", impact = "Higher values strike mobs farther away.")
    double radius = 4D;

    public Config() {
      cooldownMillisByLevel = new long[]{20_000L, 16_000L, 12_000L};
    }
  }
}
