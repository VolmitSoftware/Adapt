package art.arcane.adapt.content.mutation.pairs.unarmed;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.ability.AbilityDamage;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.ContentIds;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.hud.HudGlyph;
import art.arcane.adapt.api.hud.HudStatus;
import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.unarmed.UnarmedFx;
import art.arcane.adapt.content.adaptation.unarmed.upgraded.UnbrokenCombo;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.Roots;
import art.arcane.adapt.content.mutation.pairs.TargetRules;
import art.arcane.adapt.content.mutation.signature.IronGuard;
import art.arcane.adapt.content.skill.UnarmedDeclarations;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.value.Id;
import org.jetbrains.annotations.Nullable;

import java.util.Map;
import java.util.UUID;

/**
 * Unarmed leading Blocking, third ability: an Iron Guard parry adds Unbroken Combo stacks, a parried mob also readies
 * the finisher, and a finisher soon after hits again with the damage the parry caught and knocks the target down.
 */
public final class LoadedPalms extends PairAbility<LoadedPalms.Config> {
  private static final Id SLOWNESS = Id.minecraft("slowness");
  private final Map<UUID, Long> resets = playerState();
  private final Map<UUID, Loaded> loaded = playerState();
  private Subscription parries = Subscription.NONE;

  public LoadedPalms(MutationSlot slot) {
    super(slot, Config.class, ContentIds.itemOr(Id.minecraft("heavy_core"), Id.minecraft("obsidian")));
    requires(UnbrokenCombo.ID);
  }

  @Override
  protected void onRuntimeActivated() {
    parries = IronGuard.onParry(this::parried);
  }

  @Override
  public void unregister() {
    parries.cancel();
    super.unregister();
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().multiplierByLevel, level), 0), 1);
  }

  /** What one parry caught: the mob or player that struck, and the damage the parry stopped. */
  private record Parry(@Nullable LivingRef attacker, double damage) {
  }

  /** The caught damage waiting for a finisher, and when the parry happened. */
  private record Loaded(double damage, long at) {
  }

  /** Runs a tick later: Iron Guard is still mid-effect for the player when it tells its listeners. */
  private void parried(PlayerRef defender, @Nullable LivingRef attacker, double damage) {
    if (getActiveLevel(defender) > 0) {
      AdaptApi.scheduler().runEntity(defender,
          () -> fire(defender, attacker, defender.location(), false, new Parry(attacker, damage)), 1);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    Parry parry = context(Parry.class);
    UnbrokenCombo combo = UnarmedKit.combo(use.player());
    if (parry == null || combo == null) {
      return Outcome.MISSED;
    }
    PlayerRef player = use.player();
    Config c = getConfig();
    combo.addStacks(player, c.stacks);
    long now = System.currentTimeMillis();
    boolean mob = parry.attacker() != null && !(parry.attacker() instanceof PlayerRef);
    boolean farmed = parry.attacker() != null && Mutations.farmed(player, parry.attacker());
    if (mob && !farmed) {
      Long last = resets.get(player.uuid());
      if (last == null || now - last >= c.resetSpacingMillis) {
        combo.readyFinisher(player);
        resets.put(player.uuid(), now);
      }
    }
    if (!farmed) {
      loaded.put(player.uuid(), new Loaded(Math.min(parry.damage(), c.storedCap), now));
      HudStatus.duration(player.uuid(), this, now, c.windowMillis);
    }
    UnarmedFx.cue(this, player, UnarmedDeclarations.cue("loaded_palms"), FxArgs.builder().flag("finish", false)
        .integer("stacks", c.stacks).build(), player, (FxEmitter fx) -> fx
        .particle(Particles.CRIT, 3, 0.3D, 0.2D, 0.3D, 0.1D, 0.05D)
        .sound(Sounds.ITEM_SHIELD_BLOCK, 0.7F, 1.3F));
    return Outcome.INSTANT;
  }

  /** The finisher after a parry also deals the caught damage and knocks the target down. */
  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDamageByEntityEvent e) {
    if (!(e.damager() instanceof PlayerRef player) || !(e.entity() instanceof LivingRef victim)) {
      return;
    }
    Loaded stored = loaded.get(player.uuid());
    int level = getActiveLevel(player);
    UnbrokenCombo combo = UnarmedKit.combo(player);
    if (stored == null || level <= 0 || combo == null || !combo.finished(player, e)) {
      return;
    }
    loaded.remove(player.uuid());
    HudStatus.clear(player.uuid(), this, HudGlyph.DURATION);
    Config c = getConfig();
    if (System.currentTimeMillis() - stored.at() > c.windowMillis || !canDamageTarget(player, victim)) {
      return;
    }
    boolean againstPlayer = victim instanceof PlayerRef;
    double amount = stored.damage() * byLevel(c.multiplierByLevel, level) * (againstPlayer ? c.playerScale : 1D);
    if (amount > 0D) {
      AbilityDamage.deal(victim, amount, player);
    }
    knockDown(player, victim);
    UnarmedFx.cue(this, victim, UnarmedDeclarations.cue("loaded_palms"), FxArgs.builder().flag("finish", true)
        .number("height", victim.height()).build(), player, (FxEmitter fx) -> fx
        .particle(Particles.CRIT, 6, 0.3D, 0.4D, 0.3D, 0.1D, 0.05D)
        .sound(Sounds.ENTITY_IRON_GOLEM_ATTACK, 0.7F, 1.0F));
  }

  /** Mobs are dazed; a player, or a mob a daze refuses, is slowed instead, bosses for half as long. */
  private void knockDown(PlayerRef player, LivingRef victim) {
    Config c = getConfig();
    if (victim instanceof PlayerRef) {
      victim.addEffect(EffectInstance.of(SLOWNESS, c.knockdownTicks, c.playerSlowAmplifier));
    } else if (!Roots.daze(this, victim, c.knockdownTicks, player)) {
      victim.addEffect(EffectInstance.of(SLOWNESS, TargetRules.isBoss(victim) ? c.knockdownTicks / 2 : c.knockdownTicks,
          c.mobSlowAmplifier));
    }
  }

  @ConfigDescription("An Iron Guard parry adds combo stacks and readies the finisher, which then hits again with the caught damage.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Unbroken Combo stacks one parry adds.", impact = "Higher values fill the combo faster.")
    int stacks = 3;
    @ConfigDoc(value = "Time after a parry the finisher still returns the caught damage, in milliseconds.", impact = "Higher values give more time to finish.")
    long windowMillis = 3000L;
    @ConfigDoc(value = "Share of the caught damage the finisher returns at levels 1, 2 and 3.", impact = "Higher values make the loaded finisher hit harder.")
    double[] multiplierByLevel = {1D, 1.5D, 2D};
    @ConfigDoc(value = "Most damage one parry stores, before the multiplier.", impact = "Higher values let big hits be cashed in.")
    double storedCap = 20D;
    @ConfigDoc(value = "Least time between two finisher resets from parried mobs, in milliseconds.", impact = "Lower values ready the finisher more often.")
    long resetSpacingMillis = 8000L;
    @ConfigDoc(value = "Share of the returned damage dealt to players.", impact = "Higher values make the loaded finisher hit players harder.")
    double playerScale = 0.5D;
    @ConfigDoc(value = "Ticks the target is knocked down.", impact = "Higher values keep the target down longer.")
    int knockdownTicks = 20;
    @ConfigDoc(value = "Slowness amplifier on a knocked down player; 1 is Slowness II.", impact = "Higher values slow players more.")
    int playerSlowAmplifier = 1;
    @ConfigDoc(value = "Slowness amplifier on a mob a daze cannot hold; 3 is Slowness IV.", impact = "Higher values slow it more.")
    int mobSlowAmplifier = 3;
  }
}
