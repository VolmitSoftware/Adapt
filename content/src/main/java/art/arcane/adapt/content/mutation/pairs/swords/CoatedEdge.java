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
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.sword.SwordsPairCues;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.RegistryLookup;
import art.arcane.adapt.platform.data.DataCodecs;
import art.arcane.adapt.platform.data.DataKey;
import art.arcane.adapt.platform.entity.EffectCategory;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.item.PotionContents;
import art.arcane.adapt.platform.value.Id;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import art.arcane.adapt.content.adaptation.sword.FidelityKit;
import art.arcane.adapt.content.skill.SwordsDeclarations;
import art.arcane.adapt.platform.value.Rgb;

/**
 * Swords leading Brewing, first ability: with a harmful potion in the off hand, each sword hit lands part of its
 * effects on the target; the potion is used up after a few hits.
 */
public final class CoatedEdge extends PairAbility<CoatedEdge.Config> {
  private static final Rgb COAT = Rgb.of(0x7B3FA0);
  private static final Set<Id> POTIONS = Set.of(Id.minecraft("potion"), Id.minecraft("splash_potion"),
      Id.minecraft("lingering_potion"));
  private static final DataKey<Integer> HITS = DataKey.adapt("coated_edge_hits", DataCodecs.INT);

  public CoatedEdge(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("splash_potion"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().durationShareByLevel, level), 0), 1);
    statLore(v, getConfig().hitsPerPotion, 2);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDamageByEntityEvent e) {
    if (e.isCancelled()) {
      return;
    }
    MeleeContext combat = resolveMeleeContext(e, ItemKinds::isSword);
    if (combat == null || getActiveLevel(combat.attacker()) <= 0
        || harmful(combat.attacker().inventory().offHand()).isEmpty()) {
      return;
    }
    fire(combat.attacker(), combat.target(), combat.target().location(), false);
  }

  @Override
  public Outcome run(BlockUse use) {
    LivingRef target = use.target();
    PlayerRef player = use.player();
    ItemRef potion = player.inventory().offHand();
    List<EffectInstance> effects = harmful(potion);
    if (target == null || effects.isEmpty()) {
      return Outcome.MISSED;
    }
    double share = byLevel(getConfig().durationShareByLevel, use.level());
    int longest = 0;
    for (EffectInstance effect : effects) {
      int ticks = Math.max(getConfig().minimumTicks, (int) Math.round(effect.durationTicks() * share));
      target.addEffect(EffectInstance.of(effect.type(), ticks, effect.amplifier()));
      longest = Math.max(longest, ticks);
    }
    spendCharge(player, potion);
    FidelityKit.layer(player, SwordsDeclarations.LAYER_BLADE_COAT, COAT,
        Math.max(0, getConfig().hitsPerPotion - potion.data().getOrDefault(HITS, 0)), longest);
    cue(target.location().add(0, 1, 0), new FxCue(SwordsPairCues.COATED_EDGE, FxArgs.builder().vector("direction", player.location().direction()).color("color", COAT).build()), FxPriority.COMBAT, FxKind.AESTHETIC, player, (FxEmitter emitter) -> emitter
        .particle(Particles.WITCH, 6, 0.2D, 0.3D, 0.2D, 0.05D, 0D));
    return Outcome.lasting(target, longest);
  }

  private void spendCharge(PlayerRef player, ItemRef potion) {
    int hits = potion.data().getOrDefault(HITS, 0) + 1;
    if (hits < getConfig().hitsPerPotion) {
      potion.data().set(HITS, hits);
      player.inventory().setOffHand(potion);
      return;
    }
    if (potion.amount() > 1) {
      potion.data().remove(HITS.id());
      potion.setAmount(potion.amount() - 1);
      player.inventory().setOffHand(potion);
      return;
    }
    player.inventory().setOffHand(AdaptApi.platform().host().items().create(Id.minecraft("glass_bottle")));
  }

  /** The harmful effects with a duration that {@code potion} carries; empty for anything that is not a potion. */
  private static List<EffectInstance> harmful(@Nullable ItemRef potion) {
    if (potion == null || potion.isEmpty() || !POTIONS.contains(potion.type())) {
      return List.of();
    }
    PotionContents contents = potion.potionContents().orElse(null);
    if (contents == null) {
      return List.of();
    }
    RegistryLookup registries = AdaptApi.platform().host().registries();
    List<EffectInstance> all = new ArrayList<>(contents.customEffects());
    if (contents.potion() != null) {
      all.addAll(registries.potionEffects(contents.potion()));
    }
    List<EffectInstance> harmful = new ArrayList<>();
    for (EffectInstance effect : all) {
      if (registries.effectCategory(effect.type()) == EffectCategory.HARMFUL && !registries.isInstantEffect(effect.type())
          && !effect.isInfinite() && effect.durationTicks() > 0) {
        harmful.add(effect);
      }
    }
    return harmful;
  }

  @ConfigDescription("A harmful potion in the off hand coats your sword hits with part of its effects.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Share of each effect's duration one hit lands at levels 1, 2 and 3.", impact = "Higher values make each coated hit last longer.")
    double[] durationShareByLevel = {0.10D, 0.15D, 0.20D};
    @ConfigDoc(value = "Hits one potion coats before it is used up.", impact = "Higher values stretch each potion over more hits.")
    int hitsPerPotion = 5;
    @ConfigDoc(value = "Shortest effect one coated hit lands, in ticks.", impact = "Higher values keep short potions useful.")
    int minimumTicks = 20;
  }
}
