package art.arcane.adapt.content.mutation.pairs.swords;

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
import art.arcane.adapt.content.adaptation.sword.SwordsHeirloomEdge;
import art.arcane.adapt.content.adaptation.sword.SwordsPairCues;
import art.arcane.adapt.content.item.ItemVariants;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.data.DataCodecs;
import art.arcane.adapt.platform.data.DataKey;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.EntityDeathEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import org.jetbrains.annotations.Nullable;

/** Swords leading Nether, second ability: an heirloom sword that has killed enough blazes sets its targets alight. */
public final class BlazeHeirloom extends PairAbility<BlazeHeirloom.Config> {
  static final DataKey<Integer> BLAZE_KILLS_KEY = DataKey.adapt("blaze_heirloom_kills", DataCodecs.INT);
  private static final Id BLAZE = Id.minecraft("blaze");

  public BlazeHeirloom(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("blaze_rod"));
    requires(SwordsHeirloomEdge.ID);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, byLevel(getConfig().blazeKillsByLevel, level), 1);
    statLore(v, Format.duration(byLevel(getConfig().igniteTicksByLevel, level) * 50D, 0), 2);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDeathEvent e) {
    PlayerRef killer = SwordsKit.swordKiller(e);
    if (killer == null || !BLAZE.equals(e.entity().type()) || getActiveLevel(killer) <= 0 || heirloom(killer) == null) {
      return;
    }
    ItemRef hand = killer.inventory().mainHand();
    if (!hand.data().has(SwordsHeirloomEdge.FLAG_KEY)) {
      return;
    }
    hand.data().set(BLAZE_KILLS_KEY, hand.data().getOrDefault(BLAZE_KILLS_KEY, 0) + 1);
    if (awake(hand, getActiveLevel(killer))) {
      ItemVariants.apply(hand, ItemVariants.BLAZE_HEIRLOOM);
    }
    killer.inventory().setMainHand(hand);
  }

  @LearnerOnly(Actor.DAMAGER)
  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDamageByEntityEvent e) {
    MeleeContext combat = resolveMeleeContext(e, ItemKinds::isSword);
    if (combat == null || heirloom(combat.attacker()) == null || !awake(combat.mainHand(), combat.level())) {
      return;
    }
    fire(combat.attacker(), combat.target(), combat.target().location(), false);
  }

  @Override
  public Outcome run(BlockUse use) {
    LivingRef target = use.target();
    if (target == null) {
      return Outcome.MISSED;
    }
    int ticks = byLevel(getConfig().igniteTicksByLevel, use.level());
    if (target.fireTicks() >= ticks) {
      return Outcome.MISSED;
    }
    target.setFireTicks(ticks);
    cue(target.location().add(0, 1, 0), new FxCue(SwordsPairCues.BLAZE_HEIRLOOM, FxArgs.builder()
            .vector("direction", use.player().location().direction()).build()), FxPriority.COMBAT, FxKind.AESTHETIC,
        use.player(), (FxEmitter emitter) -> emitter.particle(Particles.FLAME, 6, 0.3D, 0.4D, 0.3D, 0.02D, 0D));
    return Outcome.INSTANT;
  }

  /** Whether {@code sword} is an heirloom that has banked the blaze kills {@code level} needs. */
  boolean awake(@Nullable ItemRef sword, int level) {
    return sword != null && sword.data().has(SwordsHeirloomEdge.FLAG_KEY)
        && sword.data().getOrDefault(BLAZE_KILLS_KEY, 0) >= byLevel(getConfig().blazeKillsByLevel, level);
  }

  private static @Nullable SwordsHeirloomEdge heirloom(PlayerRef player) {
    SwordsHeirloomEdge heirloom = PairAbility.owned(SwordsHeirloomEdge.ID, SwordsHeirloomEdge.class);
    return heirloom == null || !heirloom.isEnabled() || heirloom.getActiveLevel(player) <= 0 ? null : heirloom;
  }

  @ConfigDescription("An heirloom sword that has killed enough blazes sets the creatures it hits on fire.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Blaze kills an heirloom sword needs before it burns, at levels 1, 2 and 3.", impact = "Lower values wake the fire sooner.")
    int[] blazeKillsByLevel = {12, 8, 5};
    @ConfigDoc(value = "How long a hit sets the target burning, in ticks, at levels 1, 2 and 3.", impact = "Higher values burn longer.")
    int[] igniteTicksByLevel = {60, 100, 140};
  }
}
