package art.arcane.adapt.content.mutation.pairs.taming;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.nether.NetherSkeletonHarvest;
import art.arcane.adapt.content.adaptation.nether.upgraded.WitherKing;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDeathEvent;
import art.arcane.adapt.platform.value.Id;

/** Taming leading Nether, third ability: a wither skeleton your pet kills counts as yours for Wither Harvest. */
public final class PackHarvest extends PairAbility<PackHarvest.Config> {
  private static final Id WITHER_SKELETON = Id.minecraft("wither_skeleton");

  public PackHarvest(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("coal"));
    requires(WitherKing.ID);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().shareByLevel, level), 0), 1);
  }

  @Override
  public boolean paysOut() {
    return true;
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(EntityDeathEvent e) {
    if (e.platformCancelled() || !WITHER_SKELETON.equals(e.entity().type())) {
      return;
    }
    LivingRef pet = PetEvents.killer(e);
    PlayerRef owner = PetEvents.owner(pet);
    if (owner == null || !PetEvents.petKill(e, owner) || getActiveLevel(owner) <= 0 || harvestLevel(owner) <= 0) {
      return;
    }
    fire(owner, e.entity(), e.entity().location(), Mutations.farmed(owner, e.entity()), e);
  }

  @Override
  public Outcome run(BlockUse use) {
    EntityDeathEvent e = context(EntityDeathEvent.class);
    WitherKing king = PairAbility.owned(WitherKing.ID, WitherKing.class);
    int kingLevel = harvestLevel(use.player());
    if (e == null || king == null || kingLevel <= 0) {
      return Outcome.MISSED;
    }
    double share = byLevel(getConfig().shareByLevel, use.level());
    NetherSkeletonHarvest.harvest(this, use.player(), e, Math.max(1, (int) Math.round(king.getBonusBones(kingLevel) * share)),
        Math.max(1, (int) Math.round(king.getBonusCoal(kingLevel) * share)), king.getSkullChance(kingLevel) * share);
    return Outcome.INSTANT;
  }

  private static int harvestLevel(PlayerRef player) {
    WitherKing king = PairAbility.owned(WitherKing.ID, WitherKing.class);
    return king == null || !king.isEnabled() ? 0 : king.getActiveLevel(player);
  }

  @ConfigDescription("Wither skeletons your pets kill drop your Wither Harvest bonus.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Share of your Wither Harvest bonus bones, coal and skull chance at levels 1, 2 and 3.", impact = "Higher values make pet kills drop more.")
    double[] shareByLevel = {0.5D, 0.75D, 1D};
  }
}
