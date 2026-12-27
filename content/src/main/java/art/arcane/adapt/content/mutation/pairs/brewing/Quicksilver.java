package art.arcane.adapt.content.mutation.pairs.brewing;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.Fx;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxAttach;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.agility.AgilityDash;
import art.arcane.adapt.content.adaptation.agility.AgilityRecharge;
import art.arcane.adapt.content.adaptation.agility.upgraded.Skyrunner;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.BrewingDeclarations;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.AreaEffectCloudApplyEvent;
import art.arcane.adapt.platform.event.entity.EntityPotionEffectEvent;
import art.arcane.adapt.platform.event.entity.PotionSplashEvent;
import art.arcane.adapt.platform.event.player.PlayerDeathEvent;
import art.arcane.adapt.platform.event.player.PlayerItemConsumeEvent;
import art.arcane.adapt.platform.item.PotionContents;
import art.arcane.adapt.platform.value.Id;
import org.jetbrains.annotations.Nullable;

import java.util.Collection;
import java.util.Map;
import java.util.UUID;

/**
 * Brewing leading Agility, first ability: while a Speed potion you brewed runs on you, drunk, splashed on you or taken
 * from your own lingering cloud, every Agility move recharges faster and the air dash holds extra charges. A mutated
 * Agility line dashes through Skyrunner, so the extra charges go there. Both end with the Speed: the run is checked
 * when an effect changes, never per tick.
 */
public final class Quicksilver extends PairAbility<Quicksilver.Config> {
  private static final Id SPEED = Id.minecraft("speed");
  /** Vanilla gives a lingering cloud's effects at a quarter of the potion's length each round. */
  private static final int CLOUD_SHARE = 4;
  private static volatile @Nullable Quicksilver live;
  private final Map<UUID, Run> running = playerState();
  private final Subscription chargeSource;
  private final Subscription moves;

  public Quicksilver(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("sugar"));
    AgilityRecharge.contribute(getId(), this::faster);
    chargeSource = Skyrunner.chargeSource(getId(), this::extraCharges);
    moves = Skyrunner.onMove(this::moved);
    live = this;
  }

  @Override
  public void unregister() {
    super.unregister();
    AgilityRecharge.contribute(getId(), (PlayerRef p) -> 0D);
    chargeSource.cancel();
    moves.cancel();
    if (live == this) {
      live = null;
    }
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().rechargeBonusByLevel, level), 0), 1);
    statLore(v, byLevel(getConfig().extraDashChargesByLevel, level), 2);
  }

  /** Speed among {@code effects}, from one of {@code player}'s own brews that Blast Vault gave them. */
  static void ownSpeed(PlayerRef player, Collection<EffectInstance> effects) {
    Quicksilver ability = live;
    EffectInstance speed = speed(effects);
    if (ability != null && speed != null) {
      ability.start(player, speed.durationTicks());
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerItemConsumeEvent e) {
    EffectInstance speed = e.isCancelled() || !Brews.brewedBy(e.item(), e.player()) ? null : speed(Brews.effects(e.item()));
    if (speed != null) {
      start(e.player(), speed.durationTicks());
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PotionSplashEvent e) {
    PlayerRef thrower = e.isCancelled() ? null : Brews.brewerThrew(e.potion(), e.item());
    EffectInstance speed = thrower == null ? null : speed(e.effects());
    if (speed == null) {
      return;
    }
    for (Map.Entry<LivingRef, Double> hit : e.affected().entrySet()) {
      if (hit.getKey().uuid().equals(thrower.uuid()) && hit.getValue() > 0D) {
        start(thrower, (int) Math.round(speed.durationTicks() * hit.getValue()));
      }
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(AreaEffectCloudApplyEvent e) {
    UUID brewer = e.isCancelled() ? null : Brews.cloudBrewer(e.cloud());
    if (brewer == null) {
      return;
    }
    for (LivingRef living : e.affected()) {
      if (living.uuid().equals(brewer) && living instanceof PlayerRef player) {
        EffectInstance speed = speed(Brews.effects(cloudContents(e)));
        if (speed != null) {
          start(player, speed.durationTicks() / CLOUD_SHARE);
        }
      }
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityPotionEffectEvent e) {
    if (e.isCancelled() || !SPEED.equals(e.modifiedType()) || !(e.entity() instanceof PlayerRef player)
        || !running.containsKey(player.uuid())) {
      return;
    }
    if (e.action() == EntityPotionEffectEvent.Action.REMOVED || e.action() == EntityPotionEffectEvent.Action.CLEARED) {
      stop(player);
    } else {
      AdaptApi.scheduler().runEntity(player, () -> AgilityDash.extraChargesChanged(player), 1L);
    }
  }

  /** Mod loaders respawn a player without their effects and send no event for it. */
  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerDeathEvent e) {
    stop(e.player());
  }

  @Override
  public Outcome run(BlockUse use) {
    Start start = context(Start.class);
    if (start == null) {
      return Outcome.MISSED;
    }
    PlayerRef player = use.player();
    FxAttach trail = Fx.attach(this, player, new FxCue(BrewingDeclarations.Cues.QUICKSILVER,
        FxArgs.builder().integer("level", use.level()).build()), FxKind.AESTHETIC, player);
    if (!trail.active()) {
      plainTrail(player);
    }
    running.put(player.uuid(), new Run(start.until(), trail));
    // The drink and splash events come before the Speed lands on the player.
    AdaptApi.scheduler().runEntity(player, () -> AgilityDash.extraChargesChanged(player), 1L);
    expireAt(player, start.until());
    return Outcome.QUIET;
  }

  /** True while a Speed from one of the player's own brews runs on them. */
  boolean active(PlayerRef player) {
    Run run = running.get(player.uuid());
    if (run == null) {
      return false;
    }
    if (AdaptApi.clock().tick() >= run.until() || player.effect(SPEED) == null) {
      stop(player);
      return false;
    }
    return true;
  }

  private void start(PlayerRef player, int ticks) {
    if (ticks <= 0 || getActiveLevel(player) <= 0) {
      return;
    }
    long until = AdaptApi.clock().tick() + ticks;
    Run run = running.get(player.uuid());
    if (run != null) {
      if (until > run.until()) {
        running.put(player.uuid(), new Run(until, run.trail()));
        expireAt(player, until);
      }
      return;
    }
    fire(player, null, player.location(), false, new Start(until));
  }

  private void stop(PlayerRef player) {
    Run run = running.remove(player.uuid());
    if (run != null) {
      run.trail().end();
      AgilityDash.extraChargesChanged(player);
    }
  }

  private void expireAt(PlayerRef player, long until) {
    long delay = Math.max(1L, until - AdaptApi.clock().tick() + 1L);
    AdaptApi.scheduler().runEntity(player, () -> {
      Run run = running.get(player.uuid());
      if (run != null && AdaptApi.clock().tick() >= run.until()) {
        stop(player);
      }
    }, delay);
  }

  private double faster(PlayerRef player) {
    int level = running.isEmpty() ? 0 : getActiveLevel(player);
    return level > 0 && active(player) ? byLevel(getConfig().rechargeBonusByLevel, level) : 0D;
  }

  private int extraCharges(PlayerRef player) {
    int level = running.isEmpty() ? 0 : getActiveLevel(player);
    return level > 0 && active(player) ? byLevel(getConfig().extraDashChargesByLevel, level) : 0;
  }

  /** A Skyrunner move made while the Speed runs chimes softly for its owner as the shortened recharge ends. */
  private void moved(PlayerRef player, Skyrunner.Move move) {
    if (!active(player)) {
      return;
    }
    plainTrail(player);
    AdaptApi.scheduler().runEntity(player, () -> Fx.sound(this, player, player.location(), Sounds.BLOCK_AMETHYST_BLOCK_CHIME,
        getConfig().chimeVolume, getConfig().chimePitch, FxKind.AESTHETIC), Math.max(1L, getConfig().chimeDelayTicks));
  }

  private void plainTrail(PlayerRef player) {
    Fx.now(this, player, FxPriority.TRAIL, FxKind.AESTHETIC, player)
        .dustHelix(SkillMaterial.AGILITY_AIR, 0.3D, 0.2D, 6, 0D, 0.6F)
        .particle(BrewFx.swirl(BrewFx.color(SPEED)), 3, 0D, 0.1D, 0D, 0.2D, 0D);
  }

  private static PotionContents cloudContents(AreaEffectCloudApplyEvent e) {
    PotionContents contents = PotionContents.EMPTY.withCustomEffects(e.customEffects());
    return e.basePotion() == null ? contents : contents.withPotion(e.basePotion());
  }

  private static @Nullable EffectInstance speed(Collection<EffectInstance> effects) {
    for (EffectInstance effect : effects) {
      if (SPEED.equals(effect.type()) && !effect.isInfinite()) {
        return effect;
      }
    }
    return null;
  }

  private record Start(long until) {
  }

  private record Run(long until, FxAttach trail) {
  }

  @ConfigDescription("While a Speed potion you brewed runs on you, Agility moves recharge faster and Air Dash holds more charges.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Share taken off every Agility move's recharge at levels 1, 2 and 3.", impact = "Higher values let moves come back sooner.")
    double[] rechargeBonusByLevel = {0.3D, 0.45D, 0.6D};
    @ConfigDoc(value = "Air Dash charges added on top of the maximum at levels 1, 2 and 3.", impact = "Higher values allow more dashes per jump.")
    int[] extraDashChargesByLevel = {1, 1, 2};
    @ConfigDoc(value = "Ticks after a Skyrunner move before its recharge chime plays.", impact = "Higher values chime later.")
    int chimeDelayTicks = 3;
    @ConfigDoc(value = "Volume of the chime when a move has recharged.", impact = "Higher values make the chime louder.")
    float chimeVolume = 0.3F;
    @ConfigDoc(value = "Pitch of the chime when a move has recharged.", impact = "Higher values make the chime brighter.")
    float chimePitch = 1.6F;
  }
}
