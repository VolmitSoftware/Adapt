package art.arcane.adapt.content.mutation.pairs.swords;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.hud.HudStatus;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.brewing.upgraded.WitchsShelf;
import art.arcane.adapt.content.adaptation.sword.SwordsPairCues;
import art.arcane.adapt.content.adaptation.sword.upgraded.TempestFlow;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.brewing.BrewFx;
import art.arcane.adapt.content.mutation.pairs.brewing.Brews;
import art.arcane.adapt.api.ability.AbilityDamage;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.PotionSplashEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Rgb;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Swords leading Brewing, third ability: a Crimson Cyclone release breaks the first harmful splash or lingering potion
 * on your hotbar over the slash centre, giving every creature you may hurt in its reach the potion's harmful effects
 * at full strength.
 */
public final class SplashCut extends PairAbility<SplashCut.Config> {
  private static final Id SPLASH_POTION = Id.minecraft("splash_potion");
  private static final Id LINGERING_POTION = Id.minecraft("lingering_potion");
  private static final int HOTBAR = 9;

  private final LungeHelpers.SlashClock slashes = new LungeHelpers.SlashClock();
  private final Set<UUID> thrown = ConcurrentHashMap.newKeySet();

  public SplashCut(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("splash_potion"));
    requires(TempestFlow.ID);
  }

  @Override
  public boolean quietVoice() {
    return true;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().radiusNoShelfByLevel, level), 1) + " blocks", 1);
    statLore(v, Format.duration(getConfig().slashClockMillis, 0), 2);
  }

  @LearnerOnly(Actor.DAMAGER)
  @Handle(priority = EventPriority.HIGH)
  public void on(EntityDamageByEntityEvent e) {
    if (!(e.damager() instanceof PlayerRef attacker) || getActiveLevel(attacker) <= 0) {
      return;
    }
    MeleeContext combat = resolveMeleeContext(e, ItemKinds::isSword);
    if (combat != null && slashes.released(e, attacker) && hotbarSlot(attacker) >= 0) {
      fire(attacker, combat.target(), combat.target().location(), false);
    }
  }

  /** A splash of ours already applied what it carries; vanilla's own pass would hit the thrower and pets again. */
  @Handle(priority = EventPriority.LOWEST)
  public void on(PotionSplashEvent e) {
    if (SPLASH_POTION.equals(e.potion().type()) && thrown.remove(e.potion().uuid())) {
      e.setCancelled(true);
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    slashes.forget(e.player().uuid());
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    LivingRef primary = use.target();
    int slot = hotbarSlot(player);
    if (primary == null || slot < 0) {
      return Outcome.MISSED;
    }
    ItemRef potion = player.inventory().item(slot);
    Loc center = primary.location();
    double radius = WitchsShelf.splashRadius(player, byLevel(getConfig().radiusNoShelfByLevel, use.level()));
    ProjectileRef launched = WitchsShelf.splashAt(player, center, potion, radius);
    if (launched == null) {
      return Outcome.MISSED;
    }
    thrown.add(launched.uuid());
    soak(player, potion, center, radius);
    player.inventory().setItem(slot, potion.copyWithAmount(potion.amount() - 1));
    Rgb color = BrewFx.color(Brews.effects(potion));
    cue(center, new FxCue(SwordsPairCues.SPLASH_CUT, FxArgs.builder().color("color", color).number("radius", radius).build()), FxPriority.COMBAT, FxKind.AESTHETIC, player, (FxEmitter emitter) -> emitter
        .particle(Particles.WITCH, 8, radius / 3D, 0.3D, radius / 3D, 0.05D, 0D));
    HudStatus.cooldown(player, this, getConfig().slashClockMillis);
    return Outcome.QUIET;
  }

  /** Gives each creature the player may hurt within {@code radius} of {@code center} the potion's harmful effects; returns how many. */
  private int soak(PlayerRef player, ItemRef potion, Loc center, double radius) {
    double share = LINGERING_POTION.equals(potion.type()) ? getConfig().lingeringShare : 1D;
    List<EffectInstance> harmful = new ArrayList<>();
    for (EffectInstance effect : Brews.effects(potion)) {
      if (Brews.harmful(effect.type()) && !effect.isInfinite()) {
        harmful.add(effect);
      }
    }
    int hit = 0;
    for (EntityRef entity : center.world().nearbyEntities(center.position(), radius, radius, radius)) {
      if (!(entity instanceof LivingRef target) || target.uuid().equals(player.uuid()) || target.isDead()
          || player.uuid().equals(target.tameOwner())
          || target.location().distance(center) >= radius || !canDamageTarget(player, target)) {
        continue;
      }
      boolean landed = false;
      for (EffectInstance effect : harmful) {
        landed |= Brews.instant(effect.type()) ? harm(player, target, effect) : target.addEffect(Brews.withDuration(effect,
            Math.max(1, (int) Math.round(effect.durationTicks() * share))));
      }
      hit += landed ? 1 : 0;
    }
    return hit;
  }

  private boolean harm(PlayerRef player, LivingRef target, EffectInstance effect) {
    double damage = getConfig().instantDamage * Math.pow(2D, effect.amplifier());
    AdaptApi.scheduler().runEntity(target, () -> AbilityDamage.deal(target, damage, player));
    return true;
  }

  /** The first hotbar slot holding a harmful splash or lingering potion, or -1. */
  private static int hotbarSlot(PlayerRef player) {
    for (int slot = 0; slot < HOTBAR; slot++) {
      ItemRef item = player.inventory().item(slot);
      if (isThrowable(item) && Brews.anyHarmful(Brews.effects(item))) {
        return slot;
      }
    }
    return -1;
  }

  private static boolean isThrowable(@Nullable ItemRef item) {
    return item != null && !item.isEmpty() && (SPLASH_POTION.equals(item.type()) || LINGERING_POTION.equals(item.type()));
  }

  @ConfigDescription("A Crimson Cyclone release breaks the first harmful splash or lingering potion on your hotbar over everything it cuts.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Radius of the broken potion without Witch's Shelf at levels 1, 2 and 3, in blocks.", impact = "Higher values reach more of the crowd; Witch's Shelf adds its own widening on top.")
    double[] radiusNoShelfByLevel = {3.5D, 4.5D, 5.5D};
    @ConfigDoc(value = "Length of Crimson Cyclone's slash clock, shown on the cooldown display, in milliseconds.", impact = "Only changes the displayed cooldown; the slash itself sets the real clock.")
    long slashClockMillis = 6_000L;
    @ConfigDoc(value = "Share of a lingering potion's listed length its creatures get at once.", impact = "Higher values make a lingering potion hit as long as a splash.")
    double lingeringShare = 0.25D;
    @ConfigDoc(value = "Base damage of an instant harming potion before its level doubles it.", impact = "Higher values make instant harming hit harder.")
    double instantDamage = 6D;
  }
}
