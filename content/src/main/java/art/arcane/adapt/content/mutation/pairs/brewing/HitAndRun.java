package art.arcane.adapt.content.mutation.pairs.brewing;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.attribute.AdaptAttributeService;
import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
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
import art.arcane.adapt.content.adaptation.brewing.BrewHits;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.BrewingDeclarations;
import art.arcane.adapt.platform.entity.AttributeOperation;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.AreaEffectCloudApplyEvent;
import art.arcane.adapt.platform.event.entity.PotionSplashEvent;
import art.arcane.adapt.platform.event.player.PlayerDeathEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Brewing leading Agility, third ability: every creature a harmful splash or cloud you brewed hits pays a move back.
 * The first hit resets Blast Vault unless the splash was a Blast Vault throw, each hit adds an air dash charge above
 * the maximum for a few seconds (Skyrunner's, the dash of a mutated Agility line), every recharging Agility move finishes at once, and mobs hit are slowed. A lingering
 * cloud counts each creature once.
 */
public final class HitAndRun extends PairAbility<HitAndRun.Config> {
  private static final String SLOW_SLOT = "slow";
  private static final double CHEST = 0.6D;
  private static volatile @Nullable HitAndRun live;
  private final Map<UUID, Bonus> bonuses = playerState();
  private final Map<UUID, Counted> clouds = new ConcurrentHashMap<>();
  private final Subscription chargeSource;

  public HitAndRun(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("glass_bottle"));
    chargeSource = Skyrunner.chargeSource(getId(), this::bonusCharges);
    live = this;
  }

  @Override
  public void unregister() {
    super.unregister();
    chargeSource.cancel();
    clouds.clear();
    if (live == this) {
      live = null;
    }
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, byLevel(getConfig().bonusChargesByLevel, level), 1);
    statLore(v, Format.pc(byLevel(getConfig().mobSlowByLevel, level), 0), 2);
  }

  /** Pays out the creatures a Blast Vault splash hit, without resetting Blast Vault. */
  static void vaulted(PlayerRef thrower, List<LivingRef> hits, Loc at) {
    HitAndRun ability = live;
    if (ability != null) {
      ability.land(thrower, hits, at, true);
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PotionSplashEvent e) {
    PlayerRef thrower = e.isCancelled() ? null : Brews.brewerThrew(e.potion(), e.item());
    if (thrower != null) {
      land(thrower, BrewHits.harmfulHits(this, e), e.potion().location(), false);
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(AreaEffectCloudApplyEvent e) {
    if (e.isCancelled() || !(e.source() instanceof PlayerRef thrower) || getActiveLevel(thrower) <= 0) {
      return;
    }
    List<LivingRef> hits = BrewHits.harmfulHits(this, e);
    if (hits.isEmpty()) {
      return;
    }
    long now = AdaptApi.clock().tick();
    clouds.values().removeIf((Counted counted) -> now - counted.since() > getConfig().cloudMemoryTicks);
    Counted counted = clouds.computeIfAbsent(e.cloud().uuid(), (UUID ignored) -> new Counted(now, ConcurrentHashMap.newKeySet()));
    List<LivingRef> fresh = new ArrayList<>();
    for (LivingRef hit : hits) {
      if (counted.creatures().add(hit.uuid())) {
        fresh.add(hit);
      }
    }
    land(thrower, fresh, e.cloud().location(), false);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerDeathEvent e) {
    bonuses.remove(e.player().uuid());
  }

  @Override
  public Outcome run(BlockUse use) {
    Payout payout = context(Payout.class);
    if (payout == null) {
      return Outcome.MISSED;
    }
    PlayerRef player = use.player();
    if (!payout.fromVault()) {
      BlastVault.resetCooldown(player);
    }
    int charges = grant(player, payout.hits().size(), use.level());
    AgilityRecharge.finishAll(player);
    int slowTicks = (int) (getConfig().mobSlowMillis / 50L);
    double slow = byLevel(getConfig().mobSlowByLevel, use.level());
    for (int i = 0; i < payout.hits().size(); i++) {
      LivingRef hit = payout.hits().get(i);
      if (!(hit instanceof PlayerRef)) {
        AdaptAttributeService.get().applyTimed(hit, getId().toString(), SLOW_SLOT, Attributes.MOVEMENT_SPEED, -slow,
            AttributeOperation.ADD_MULTIPLIED_TOTAL, slowTicks);
      }
      if (i < ACCENT_CAP) {
        streak(player, hit, charges, i == 0);
      }
    }
    return Outcome.QUIET;
  }

  private void land(PlayerRef thrower, List<LivingRef> hits, Loc at, boolean fromVault) {
    if (!hits.isEmpty() && getActiveLevel(thrower) > 0) {
      fire(thrower, null, at, false, new Payout(List.copyOf(hits), fromVault));
    }
  }

  /** Adds {@code hits} timed Air Dash charges up to the level cap and returns how many the player now holds. */
  private int grant(PlayerRef player, int hits, int level) {
    long now = AdaptApi.clock().tick();
    long ticks = Math.max(1L, getConfig().bonusChargeMillis / 50L);
    Bonus held = bonuses.get(player.uuid());
    int before = held == null || held.until() <= now ? 0 : held.count();
    int count = Math.min(byLevel(getConfig().bonusChargesByLevel, level), before + hits);
    long until = now + ticks;
    bonuses.put(player.uuid(), new Bonus(count, until));
    AgilityDash.extraChargesChanged(player);
    AdaptApi.scheduler().runEntity(player, () -> expire(player, until), ticks);
    return count;
  }

  private void expire(PlayerRef player, long until) {
    Bonus held = bonuses.get(player.uuid());
    if (held != null && held.until() == until) {
      bonuses.remove(player.uuid(), held);
      AgilityDash.extraChargesChanged(player);
    }
  }

  private int bonusCharges(PlayerRef player) {
    Bonus held = bonuses.isEmpty() ? null : bonuses.get(player.uuid());
    return held == null || held.until() <= AdaptApi.clock().tick() ? 0 : held.count();
  }

  /** A silver streak from the creature to the player, the held charges as pips at their feet, and one chime. */
  private void streak(PlayerRef player, LivingRef hit, int charges, boolean chime) {
    Loc at = hit.location();
    Loc to = player.location().add(0D, player.height() * CHEST, 0D);
    cue(at, new FxCue(BrewingDeclarations.Cues.HIT_AND_RUN, FxArgs.builder().vector("to", to.position())
        .integer("pips", charges).flag("chime", chime).build()), FxPriority.COMBAT, FxKind.AESTHETIC, player,
        (FxEmitter fallback) -> {
          fallback.dustBurst(SkillMaterial.AGILITY_AIR, 4, 0.2D, 0.7F);
          if (at.sameWorld(to)) {
            fallback.line(Particles.END_ROD, to.x() - at.x(), to.y() - at.y(), to.z() - at.z(), 8);
          }
          if (chime) {
            fallback.only(player).sound(Sounds.BLOCK_AMETHYST_BLOCK_CHIME, 0.5F, 1.5F);
          }
        });
  }

  private record Payout(List<LivingRef> hits, boolean fromVault) {
  }

  private record Bonus(int count, long until) {
  }

  private record Counted(long since, Set<UUID> creatures) {
  }

  @ConfigDescription("Creatures your harmful splash hits reset Blast Vault, recharge your Agility moves and add Air Dash charges.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Most Air Dash charges held above the maximum at levels 1, 2 and 3; each creature hit adds one.", impact = "Higher values allow more dashes after a throw.")
    int[] bonusChargesByLevel = {1, 2, 3};
    @ConfigDoc(value = "How long the extra Air Dash charges last, in milliseconds.", impact = "Higher values keep them longer.")
    long bonusChargeMillis = 8_000L;
    @ConfigDoc(value = "Share of speed mobs hit lose at levels 1, 2 and 3.", impact = "Higher values slow mobs more.")
    double[] mobSlowByLevel = {0.3D, 0.4D, 0.5D};
    @ConfigDoc(value = "How long mobs hit stay slowed, in milliseconds.", impact = "Higher values slow them longer.")
    long mobSlowMillis = 3_000L;
    @ConfigDoc(value = "How long a lingering cloud remembers the creatures it already paid for, in ticks.", impact = "Higher values stop a long cloud paying twice for one creature.")
    long cloudMemoryTicks = 1_200L;
  }
}
