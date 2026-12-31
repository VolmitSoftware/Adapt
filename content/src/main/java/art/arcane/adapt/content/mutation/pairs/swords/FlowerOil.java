package art.arcane.adapt.content.mutation.pairs.swords;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.ReceiveCancelledEvents;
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
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.sword.SwordsPairCues;
import art.arcane.adapt.content.adaptation.sword.SwordsWhetstoneRitual;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.data.DataCodecs;
import art.arcane.adapt.platform.data.DataKey;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.EntityDeathEvent;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import org.jetbrains.annotations.Nullable;
import art.arcane.adapt.content.adaptation.sword.FidelityKit;
import art.arcane.adapt.content.skill.SwordsDeclarations;
import art.arcane.adapt.platform.value.Rgb;

/**
 * Swords leading Herbalism, second ability: Whetstone Ritual with a flower in the off hand oils the edge. A wither
 * rose adds Wither and lily of the valley Poison to your sword hits; an oxeye daisy gives you Regeneration on kills.
 */
public final class FlowerOil extends PairAbility<FlowerOil.Config> {
  private static final Rgb PETAL = Rgb.of(0xF2A7C8);
  private static final DataKey<String> OIL = DataKey.adapt("flower_oil", DataCodecs.STRING);
  private static final DataKey<Long> OIL_UNTIL = DataKey.adapt("flower_oil_until", DataCodecs.LONG);

  public FlowerOil(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("oxeye_daisy"));
  }

  @Override
  public boolean paysOut() {
    return true;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.duration(byLevel(getConfig().effectMillisByLevel, level), 1), 1);
    statLore(v, Format.duration(byLevel(getConfig().oilMillisByLevel, level), 1), 2);
  }

  /** The effect a flower oils a blade with: wither, poison or regeneration; null for any other item. */
  static @Nullable Id oilOf(@Nullable ItemRef flower) {
    if (flower == null || flower.isEmpty()) {
      return null;
    }
    return switch (flower.type().path()) {
      case "wither_rose" -> Id.minecraft("wither");
      case "lily_of_the_valley" -> Id.minecraft("poison");
      case "oxeye_daisy" -> Id.minecraft("regeneration");
      default -> null;
    };
  }

  @LearnerOnly(Actor.PLAYER)
  @ReceiveCancelledEvents
  @Handle(priority = EventPriority.MONITOR, ignoreCancelled = false)
  public void on(PlayerInteractEvent e) {
    PlayerRef player = e.player();
    if (getActiveLevel(player) <= 0 || !Honing.grindstoneClick(e) || oilOf(player.inventory().offHand()) == null) {
      return;
    }
    SwordsWhetstoneRitual ritual = Honing.ritual();
    if (ritual != null && Honing.justSharpened(ritual, player)) {
      fire(player, null, player.location(), false, e);
    }
  }

  @LearnerOnly(Actor.DAMAGER)
  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDamageByEntityEvent e) {
    MeleeContext combat = resolveMeleeContext(e, ItemKinds::isSword);
    if (combat == null) {
      return;
    }
    Id oil = activeOil(combat.mainHand());
    if (oil != null && !oil.path().equals("regeneration")) {
      fire(combat.attacker(), combat.target(), combat.target().location(), false, e);
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDeathEvent e) {
    PlayerRef killer = SwordsKit.swordKiller(e);
    if (killer == null || getActiveLevel(killer) <= 0) {
      return;
    }
    Id oil = activeOil(killer.inventory().mainHand());
    if (oil != null && oil.path().equals("regeneration")) {
      fire(killer, null, e.entity().location(), Mutations.farmed(killer, e.entity()), e);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    int effectTicks = (int) Math.max(1L, byLevel(getConfig().effectMillisByLevel, use.level()) / 50L);
    if (context(PlayerInteractEvent.class) != null) {
      return oil(player, use.level());
    }
    ItemRef sword = player.inventory().mainHand();
    Id oil = activeOil(sword);
    if (oil == null) {
      return Outcome.MISSED;
    }
    if (context(EntityDeathEvent.class) != null) {
      player.addEffect(EffectInstance.of(oil, effectTicks, 0));
      return Outcome.INSTANT;
    }
    LivingRef target = use.target();
    if (target == null || context(EntityDamageByEntityEvent.class) == null) {
      return Outcome.MISSED;
    }
    target.addEffect(EffectInstance.of(oil, effectTicks, 0));
    return Outcome.INSTANT;
  }

  private Outcome oil(PlayerRef player, int level) {
    ItemRef flower = player.inventory().offHand();
    Id oil = oilOf(flower);
    ItemRef sword = player.inventory().mainHand();
    if (oil == null || !SwordsKit.isSword(sword)) {
      return Outcome.MISSED;
    }
    player.inventory().setOffHand(flower.amount() <= 1 ? AdaptApi.platform().host().items().empty() : flower.copyWithAmount(flower.amount() - 1));
    sword.data().set(OIL, oil.toString());
    sword.data().set(OIL_UNTIL, System.currentTimeMillis() + byLevel(getConfig().oilMillisByLevel, level));
    player.inventory().setMainHand(sword);
    FidelityKit.layer(player, SwordsDeclarations.LAYER_BLADE_COAT, PETAL, 0,
        (int) (byLevel(getConfig().oilMillisByLevel, level) / 50L));
    cue(player.location().add(0, 1, 0), new FxCue(SwordsPairCues.FLOWER_OIL, FxArgs.builder().vector("direction", player.location().direction()).color("color", PETAL).build()), FxPriority.GAMEPLAY, FxKind.AESTHETIC, player, (FxEmitter emitter) -> emitter
        .particle(Particles.HAPPY_VILLAGER, 8, 0, 0, 0, 0.4D, 0D));
    return Outcome.INSTANT;
  }

  /** The oil on {@code sword} while it lasts, else null. */
  static @Nullable Id activeOil(@Nullable ItemRef sword) {
    if (!SwordsKit.isSword(sword)) {
      return null;
    }
    String oil = sword.data().get(OIL);
    Long until = sword.data().get(OIL_UNTIL);
    return oil == null || until == null || until < System.currentTimeMillis() ? null : Id.parse(oil);
  }

  @ConfigDescription("Whetstone Ritual with a flower in the off hand oils the sword with Wither, Poison or Regeneration.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "How long the oil's effect lasts at levels 1, 2 and 3, in milliseconds.", impact = "Higher values make each oiled hit or kill last longer.")
    long[] effectMillisByLevel = {3_000L, 4_000L, 5_000L};
    @ConfigDoc(value = "How long the oil stays on the sword at levels 1, 2 and 3, in milliseconds.", impact = "Higher values let one flower last longer.")
    long[] oilMillisByLevel = {300_000L, 600_000L, 900_000L};
  }
}
