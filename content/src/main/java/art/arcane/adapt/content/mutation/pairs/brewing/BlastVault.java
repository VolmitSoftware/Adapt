package art.arcane.adapt.content.mutation.pairs.brewing;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.hud.HudGlyph;
import art.arcane.adapt.api.hud.HudStatus;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.brewing.BrewThrows;
import art.arcane.adapt.content.mutation.pairs.FallGuard;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.TargetRules;
import art.arcane.adapt.content.skill.BrewingDeclarations;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.PotionSplashEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.value.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Brewing leading Agility, second ability: sprint, look down and throw a splash you brewed at your feet, and the burst
 * throws you forward along your look. Its helpful effects reach you and your allies at the takeoff; its harmful ones
 * skip you and land on whatever stands there. The splash is taken over from vanilla, so the thrower is never hit by it.
 */
public final class BlastVault extends PairAbility<BlastVault.Config> {
  private static final Id SPLASH_BREAK = Id.minecraft("entity.splash_potion.break");
  /** Vanilla player motion: gravity and air drag per tick, and horizontal air drag per tick. */
  private static final double GRAVITY = 0.08D;
  private static final double VERTICAL_DRAG = 0.98D;
  private static final double HORIZONTAL_DRAG = 0.91D;
  private static final int MAX_FLIGHT_TICKS = 200;
  private static final Map<UUID, Long> READY_AT = new ConcurrentHashMap<>();
  private static volatile @Nullable BlastVault live;

  public BlastVault(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("firework_rocket"));
    live = this;
  }

  @Override
  public void unregister() {
    super.unregister();
    if (live == this) {
      live = null;
    }
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().distanceByLevel, level), 0), 1);
    statLore(v, Format.duration(byLevel(getConfig().vaultCooldownMillisByLevel, level), 0), 2);
  }

  /** Ends the player's Blast Vault cooldown at once; Hit and Run calls it when a splash of theirs lands a hit. */
  public static void resetCooldown(PlayerRef player) {
    if (READY_AT.remove(player.uuid()) != null) {
      BlastVault vault = live;
      if (vault != null) {
        HudStatus.clear(player.uuid(), vault, HudGlyph.COOLDOWN);
      }
    }
  }

  static boolean coolingDown(PlayerRef player) {
    Long ready = READY_AT.get(player.uuid());
    if (ready != null && ready <= AdaptApi.clock().tick()) {
      READY_AT.remove(player.uuid(), ready);
      return false;
    }
    return ready != null;
  }

  static void forget(UUID player) {
    READY_AT.remove(player);
  }

  static void clear() {
    READY_AT.clear();
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(PotionSplashEvent e) {
    BrewThrows.Throw thrown = e.isCancelled() ? null : BrewThrows.at(e.potion());
    if (thrown == null || !Brews.brewedBy(e.item(), thrown.thrower())) {
      return;
    }
    PlayerRef thrower = thrown.thrower();
    Loc at = e.potion().location();
    if (getActiveLevel(thrower) <= 0 || !thrown.sprinting() || thrown.pitch() < getConfig().minPitch
        || AdaptApi.clock().tick() - thrown.tick() > getConfig().windowTicks || !at.sameWorld(thrower.location())
        || at.distance(thrower.location()) > getConfig().maxBreakDistance || coolingDown(thrower)) {
      return;
    }
    Vault vault = new Vault(e, new ArrayList<>());
    if (fire(thrower, null, at, false, vault)) {
      HitAndRun.vaulted(thrower, vault.hits(), at);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    Vault vault = context(Vault.class);
    if (vault == null) {
      return Outcome.MISSED;
    }
    PotionSplashEvent e = vault.splash();
    PlayerRef thrower = use.player();
    Loc takeoff = e.potion().location();
    e.setCancelled(true);
    List<EffectInstance> helpful = new ArrayList<>();
    List<EffectInstance> harmful = new ArrayList<>();
    for (EffectInstance effect : e.effects()) {
      (Brews.harmful(effect.type()) ? harmful : helpful).add(effect);
    }
    if (!helpful.isEmpty()) {
      Brews.apply(thrower, helpful, null);
      Quicksilver.ownSpeed(thrower, helpful);
      double reach = getConfig().allyRadius;
      for (EntityRef entity : takeoff.world().nearbyEntities(takeoff.position(), reach, reach, reach)) {
        if (entity instanceof LivingRef ally && !ally.uuid().equals(thrower.uuid()) && TargetRules.isAlly(thrower, ally)) {
          Brews.dose(this, thrower, ally, helpful);
        }
      }
    }
    if (!harmful.isEmpty()) {
      vault.hits().addAll(Brews.burst(this, thrower, takeoff, getConfig().burstRadius, harmful, false));
    }
    Vec3 launch = launch(thrower, use.level());
    FallGuard.arm(thrower, this, getConfig().landingGuardMillis, false);
    thrower.setVelocity(launch);
    long cooldown = byLevel(getConfig().vaultCooldownMillisByLevel, use.level());
    READY_AT.put(thrower.uuid(), AdaptApi.clock().tick() + Math.max(1L, cooldown / 50L));
    HudStatus.cooldown(thrower, this, cooldown);
    Rgb color = BrewFx.color(e.effects());
    cue(takeoff, new FxCue(BrewingDeclarations.Cues.BLAST_VAULT, FxArgs.builder().color("color", color).vector("launch", launch)
        .build()), FxPriority.COMBAT, FxKind.AESTHETIC, thrower, (FxEmitter fallback) -> fallback
        .ring(BrewFx.swirl(color), getConfig().burstRadius * 0.5D, 16, 0.1D)
        .trail(BrewFx.swirl(color), launch.x(), launch.y(), launch.z(), 3D, 8)
        .chord(SPLASH_BREAK, 0.8F, 1.0F, Sounds.ENTITY_WIND_CHARGE_WIND_BURST, 0.6F, 1.1F));
    return Outcome.QUIET;
  }

  /** The throw along the player's flat look that carries them the level's distance with the fixed lift. */
  private Vec3 launch(PlayerRef player, int level) {
    double lift = getConfig().lift;
    double distance = byLevel(getConfig().distanceByLevel, level);
    Vec3 flat = Vec3.fromRotation(player.location().yaw(), 0F);
    return flat.multiply(horizontalSpeed(distance, lift)).withY(lift);
  }

  /** Horizontal speed that covers {@code distance} in the time a jump of {@code lift} takes to come back down. */
  static double horizontalSpeed(double distance, double lift) {
    double height = 0D;
    double rise = lift;
    int ticks = 0;
    while (ticks < MAX_FLIGHT_TICKS) {
      height += rise;
      rise = (rise - GRAVITY) * VERTICAL_DRAG;
      ticks++;
      if (height <= 0D) {
        break;
      }
    }
    return distance * (1D - HORIZONTAL_DRAG) / (1D - Math.pow(HORIZONTAL_DRAG, ticks));
  }

  private record Vault(PotionSplashEvent splash, List<LivingRef> hits) {
  }

  @ConfigDescription("Sprint and throw a splash you brewed at your feet: the burst throws you forward and lands its potion where you took off.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "How far the vault carries you at levels 1, 2 and 3, in blocks.", impact = "Higher values vault farther.")
    double[] distanceByLevel = {8D, 12D, 16D};
    @ConfigDoc(value = "Upward speed of every vault.", impact = "Higher values vault higher.")
    double lift = 1.2D;
    @ConfigDoc(value = "How far down you must look when you throw, in degrees.", impact = "Higher values need a steeper throw.")
    float minPitch = 60F;
    @ConfigDoc(value = "Most distance between you and the splash when it breaks, in blocks.", impact = "Higher values accept looser throws.")
    double maxBreakDistance = 2D;
    @ConfigDoc(value = "Most ticks between the throw and the splash breaking.", impact = "Higher values accept slower throws.")
    long windowTicks = 10L;
    @ConfigDoc(value = "Radius around the takeoff that the harmful effects reach, in blocks.", impact = "Higher values hit more pursuers.")
    double burstRadius = 4D;
    @ConfigDoc(value = "Radius around the takeoff within which allies get the helpful effects, in blocks.", impact = "Higher values share buffs farther.")
    double allyRadius = 4D;
    @ConfigDoc(value = "Longest a vault's landing is kept free of fall damage, in milliseconds.", impact = "Higher values cover longer flights.")
    long landingGuardMillis = 6_000L;
    @ConfigDoc(value = "Time before you can vault again at levels 1, 2 and 3, in milliseconds.", impact = "Higher values make vaults rarer.")
    long[] vaultCooldownMillisByLevel = {6_000L, 5_000L, 4_000L};
  }
}
