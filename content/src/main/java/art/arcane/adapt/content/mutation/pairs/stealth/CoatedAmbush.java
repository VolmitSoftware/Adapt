package art.arcane.adapt.content.mutation.pairs.stealth;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.hud.HudStatus;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.brewing.BrewingDoses;
import art.arcane.adapt.content.adaptation.stealth.StealthCore;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.TargetRules;
import art.arcane.adapt.content.mutation.pairs.brewing.BrewFx;
import art.arcane.adapt.content.mutation.pairs.brewing.Brews;
import art.arcane.adapt.content.skill.StealthDeclarations;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.PlayerInventoryRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Rgb;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/**
 * Stealth leading Brewing, first ability: an unseen melee hit spends the first harmful potion in your off hand or
 * hotbar and doses the target and every mob around it one level stronger and twice as long. Players get the potion's
 * plain effects. The dosed mobs beside the target do not turn on you.
 */
public final class CoatedAmbush extends PairAbility<CoatedAmbush.Config> {
  private static final Set<Id> POTIONS = Set.of(Id.minecraft("potion"), Id.minecraft("splash_potion"),
      Id.minecraft("lingering_potion"));
  private static final Id GLASS_BOTTLE = Id.minecraft("glass_bottle");
  private static final int HOTBAR = 9;
  private static final int OFF_HAND = -1;
  private static final int INFINITE_TICKS = 6_000;

  public CoatedAmbush(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("spider_eye"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().radiusByLevel, level), 0), 1);
    statLore(v, Format.duration(cooldownMillis(level), 0), 2);
  }

  @LearnerOnly(Actor.DAMAGER)
  @Handle(priority = EventPriority.HIGH)
  public void on(EntityDamageByEntityEvent e) {
    Adaptation.MeleeContext combat = resolveMeleeContext(e);
    if (combat == null || find(combat.attacker()) == null || !StealthKit.unseenBy(combat.attacker(), combat.target())) {
      return;
    }
    fire(combat.attacker(), combat.target(), combat.target().location(), false);
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    LivingRef target = use.target();
    Config c = getConfig();
    Held held = target == null ? null : find(player);
    if (held == null) {
      return Outcome.MISSED;
    }
    double radius = byLevel(c.radiusByLevel, use.level());
    List<EffectInstance> harmful = held.harmful();
    Rgb tint = BrewFx.color(harmful);
    spend(player, held);
    List<LivingRef> dosed = new ArrayList<>();
    dose(player, target, target instanceof PlayerRef ? harmful : boost(harmful), dosed);
    if (!(target instanceof PlayerRef)) {
      for (EntityRef entity : StealthCore.nearbyEntities(target.location(), radius, (EntityRef candidate) ->
          candidate instanceof MobRef mob && !mob.isDead() && !mob.uuid().equals(target.uuid()))) {
        if (dosed.size() > c.maxTargets) {
          break;
        }
        MobRef mob = (MobRef) entity;
        if (TargetRules.harmable(this, player, mob)) {
          dose(player, mob, boost(harmful), dosed);
        }
      }
    }
    for (LivingRef creature : dosed) {
      StealthCore.quietHit(player, creature.uuid(), c.calmTicks);
    }
    cue(target.location().add(0, 1, 0), new FxCue(StealthDeclarations.cue("coated_ambush"), FxArgs.builder()
            .color("tint", tint).number("radius", radius).build()), FxPriority.COMBAT, FxKind.AESTHETIC, player,
        (FxEmitter fx) -> fx.ring(BrewFx.swirl(tint), radius * 0.5D, 12, 0.08D)
            .sound(Sounds.ENTITY_PLAYER_SPLASH, 0.5F, 0.7F));
    HudStatus.cooldown(player, this, cooldownMillis(use.level()));
    return Outcome.QUIET;
  }

  private void dose(PlayerRef player, LivingRef creature, List<EffectInstance> effects, List<LivingRef> dosed) {
    BrewingDoses.doseTarget(this, player, creature, effects);
    dosed.add(creature);
  }

  /** One level stronger and twice as long, at most the configured amplifier and length. */
  private List<EffectInstance> boost(List<EffectInstance> effects) {
    Config c = getConfig();
    List<EffectInstance> boosted = new ArrayList<>(effects.size());
    for (EffectInstance effect : effects) {
      int amplifier = Math.min(Math.max(c.maxAmplifier, effect.amplifier()), effect.amplifier() + 1);
      int ticks = effect.isInfinite() ? INFINITE_TICKS
          : Math.min(Math.max(c.maxDurationTicks, effect.durationTicks()), (int) Math.round(effect.durationTicks() * c.durationScale));
      boosted.add(EffectInstance.of(effect.type(), Brews.instant(effect.type()) ? effect.durationTicks() : ticks, amplifier));
    }
    return boosted;
  }

  /** The off hand potion, else the first hotbar potion, that carries a harmful effect; null when there is none. */
  private static @Nullable Held find(PlayerRef player) {
    PlayerInventoryRef inventory = player.inventory();
    Held held = held(inventory.offHand(), OFF_HAND);
    for (int slot = 0; held == null && slot < HOTBAR; slot++) {
      held = held(inventory.item(slot), slot);
    }
    return held;
  }

  private static @Nullable Held held(@Nullable ItemRef item, int slot) {
    if (item == null || item.isEmpty() || !POTIONS.contains(item.type())) {
      return null;
    }
    List<EffectInstance> harmful = new ArrayList<>();
    for (EffectInstance effect : Brews.effects(item)) {
      if (Brews.harmful(effect.type())) {
        harmful.add(effect);
      }
    }
    return harmful.isEmpty() ? null : new Held(item, slot, harmful);
  }

  /** One bottle gone before any effect lands: a drinkable one leaves a glass bottle, a thrown one is used up. */
  private static void spend(PlayerRef player, Held held) {
    PlayerInventoryRef inventory = player.inventory();
    ItemRef item = held.item();
    if (item.amount() > 1) {
      item.setAmount(item.amount() - 1);
      put(inventory, held.slot(), item);
      return;
    }
    ItemRef left = Id.minecraft("potion").equals(item.type())
        ? AdaptApi.platform().host().items().create(GLASS_BOTTLE) : AdaptApi.platform().host().items().empty();
    put(inventory, held.slot(), left);
  }

  private static void put(PlayerInventoryRef inventory, int slot, ItemRef item) {
    if (slot == OFF_HAND) {
      inventory.setOffHand(item);
    } else {
      inventory.setItem(slot, item);
    }
  }

  private record Held(ItemRef item, int slot, List<EffectInstance> harmful) {
  }

  @ConfigDescription("An unseen hit spends a harmful potion from your off hand or hotbar and doses the target and the mobs around it one level stronger and twice as long.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Blocks around the target that the dose reaches at levels 1, 2 and 3.", impact = "Higher values dose more of a group.")
    double[] radiusByLevel = {3D, 4D, 5D};
    @ConfigDoc(value = "How many times as long each harmful effect lasts.", impact = "Higher values keep the effects on longer.")
    double durationScale = 2D;
    @ConfigDoc(value = "Highest effect level the dose can reach, counted from 0, never below the potion's own.", impact = "Higher values let a dose stack deeper.")
    int maxAmplifier = 3;
    @ConfigDoc(value = "Longest a boosted effect runs, in ticks, never below the potion's own.", impact = "Higher values allow longer doses.")
    int maxDurationTicks = 12_000;
    @ConfigDoc(value = "Most mobs besides the target one dose reaches.", impact = "Bounds work in crowded rooms.")
    int maxTargets = 16;
    @ConfigDoc(value = "How long the dosed mobs stay calm toward you, in ticks.", impact = "Higher values keep the room quiet longer.")
    int calmTicks = 60;

    public Config() {
      cooldownMillisByLevel = new long[]{6_000L, 5_000L, 4_000L};
    }
  }
}
