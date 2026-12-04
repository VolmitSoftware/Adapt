package art.arcane.adapt.content.mutation.pairs.hunter;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.item.CustomItem;
import art.arcane.adapt.api.item.VanillaUse;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.text.Text;
import art.arcane.adapt.api.text.TextFormat;
import art.arcane.adapt.content.adaptation.hunter.HunterFidelity;
import art.arcane.adapt.content.adaptation.hunter.upgraded.StalkersTrail;
import art.arcane.adapt.content.declare.AdaptIds;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.signature.PairMessages;
import art.arcane.adapt.platform.data.DataCodecs;
import art.arcane.adapt.platform.data.DataKey;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDeathEvent;
import art.arcane.adapt.platform.event.player.PlayerItemConsumeEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;

import java.util.List;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Hunter leading Brewing, third ability: killing a mob on your blood trail can leave a vial of its blood, a draught
 * that gives whoever drinks it strength for a while.
 */
public final class BloodedVial extends PairAbility<BloodedVial.Config> {
  /** The registered vial; its data is the strength it gives, in ticks. */
  public static final CustomItem.Definition<Integer> ITEM = CustomItem
      .builder(AdaptIds.Items.BLOOD_VIAL, Id.minecraft("honey_bottle"), DataCodecs.INT, 0)
      .allow(VanillaUse.USE, VanillaUse.CONSUME)
      .build();
  private static final DataKey<Integer> VIAL = DataKey.adapt("hunter-blooded-vial", DataCodecs.INT);

  public BloodedVial(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("honey_bottle"));
    registerPairItem("blooded_vial", () -> vial(1));
    requires(StalkersTrail.ID);
  }

  @Override
  public boolean paysOut() {
    return true;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().chanceByLevel, level), 0), 1);
    statLore(v, Format.duration(byLevel(getConfig().draughtTicksByLevel, level) * 50L, 0), 2);
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(EntityDeathEvent e) {
    PlayerRef killer = e.killer();
    LivingRef victim = e.entity();
    if (killer != null && !(victim instanceof PlayerRef) && getActiveLevel(killer) > 0 && HunterKit.trailed(killer, victim)) {
      fire(killer, victim, null, Mutations.farmed(killer, victim), e);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    EntityDeathEvent e = context(EntityDeathEvent.class);
    if (e == null || ThreadLocalRandom.current().nextDouble() >= byLevel(getConfig().chanceByLevel, use.level())) {
      return Outcome.MISSED;
    }
    e.drops().add(vial(use.level()));
    return Outcome.INSTANT;
  }

  /** The vial a kill leaves at {@code level}. */
  private ItemRef vial(int level) {
    int ticks = byLevel(getConfig().draughtTicksByLevel, level);
    ItemRef vial;
    if (HunterFidelity.registered()) {
      vial = ITEM.create(Integer.valueOf(ticks));
    } else {
      vial = AdaptApi.platform().host().items().create(Id.minecraft("honey_bottle"));
      vial.data().set(VIAL, ticks);
    }
    vial.setDisplayName(Text.key(PairMessages.signatureKey(getSlot()) + ".vial").resolve());
    vial.setLore(List.of(TextFormat.GRAY + Text.key(PairMessages.signatureKey(getSlot()) + ".lore2").resolve() + ": "
        + TextFormat.WHITE + Format.duration(ticks * 50L, 0)));
    return vial;
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerItemConsumeEvent e) {
    Integer ticks = e.isCancelled() || e.item() == null ? null
        : ITEM.is(e.item()) ? ITEM.read(e.item()).orElse(null) : e.item().data().get(VIAL);
    if (ticks != null && ticks > 0) {
      e.player().addEffect(EffectInstance.of(HunterKit.STRENGTH, ticks, 0));
    }
  }

  @ConfigDescription("Killing a trailed mob can leave a blooded vial that gives strength when drunk.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Chance of a vial at levels 1, 2 and 3.", impact = "Higher values leave vials more often.")
    double[] chanceByLevel = {0.1D, 0.15D, 0.2D};
    @ConfigDoc(value = "Strength the vial gives at levels 1, 2 and 3, in ticks.", impact = "Higher values make the draught last longer.")
    int[] draughtTicksByLevel = {600, 900, 1200};
  }
}
