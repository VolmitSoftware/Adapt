package art.arcane.adapt.content.mutation.pairs.unarmed;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.protection.ProtectionProbes;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.crafting.CraftingDeconstruction;
import art.arcane.adapt.content.adaptation.unarmed.upgraded.TitanFists;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.UnarmedDeclarations;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.ItemEntityRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.world.RayHit;

import java.util.List;

/** Unarmed leading Crafting, first ability: punching a dropped item takes it apart as Deconstruction does. */
public final class KnuckleBreakdown extends PairAbility<KnuckleBreakdown.Config> {
  public KnuckleBreakdown(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("shears"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().returnByLevel, level), 0), 1);
    statLore(v, Format.pc(byLevel(getConfig().ironFistsByLevel, level), 0), 2);
  }

  @Override
  public boolean paysOut() {
    return true;
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(PlayerInteractEvent e) {
    PlayerRef player = e.player();
    if (e.action() != InteractAction.LEFT_CLICK_AIR || ItemKinds.isItem(player.inventory().mainHand())
        || getActiveLevel(player) <= 0) {
      return;
    }
    Loc eye = player.eyeLocation();
    RayHit hit = player.world().rayTraceEntityHit(eye.position(), eye.direction(), getConfig().reach, 0.2D,
        (EntityRef entity) -> entity instanceof ItemEntityRef);
    if (hit != null && hit.entity() instanceof ItemEntityRef item && canSnatchItem(player, item)) {
      fire(player, null, item.location(), false, item);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    ItemEntityRef entity = context(ItemEntityRef.class);
    CraftingDeconstruction deconstruction = PairAbility.owned(CraftingDeconstruction.ID, CraftingDeconstruction.class);
    if (entity == null || !entity.isValid() || deconstruction == null) {
      return Outcome.MISSED;
    }
    ItemRef source = entity.item().copy();
    List<ItemRef> offerings = deconstruction.getDeconstructionOfferings(source);
    if (offerings.isEmpty()) {
      return Outcome.MISSED;
    }
    int full = 0;
    for (ItemRef offering : offerings) {
      full += offering.amount();
    }
    PlayerRef player = use.player();
    double share = byLevel(getConfig().returnByLevel, use.level())
        + (UnarmedKit.learned(TitanFists.ID, player) > 0 ? byLevel(getConfig().ironFistsByLevel, use.level()) : 0D);
    int amount = (int) Math.floor(full * 2D * share);
    if (amount <= 0) {
      return Outcome.MISSED;
    }
    if (!canSnatchItem(player, entity) || !ProtectionProbes.attemptItemPickup(player, entity, 0)
        || !entity.isValid() || entity.isDead()) {
      return Outcome.MISSED;
    }
    ItemRef current = entity.item();
    if (!current.isSimilar(source) || current.amount() != source.amount()) {
      return Outcome.MISSED;
    }
    Loc at = entity.location();
    entity.remove();
    while (amount > 0) {
      int stack = Math.min(amount, offerings.get(0).maxStackSize());
      at.world().dropItem(at.position(), offerings.get(0).copyWithAmount(stack));
      amount -= stack;
    }
    cue(at, FxCue.of(UnarmedDeclarations.cue("breakdown")), FxPriority.COMBAT, FxKind.AESTHETIC, player,
        (FxEmitter fx) -> fx.particle(Particles.itemCrack(source), 12, 0D, 0D, 0D, 0.15D, 0.15D)
        .sound(Sounds.BLOCK_BASALT_BREAK, 0.8F, 0.6F));
    return Outcome.INSTANT;
  }

  @ConfigDescription("Punching a dropped item with a bare hand takes it apart as Deconstruction does.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Share of the item's main material returned at levels 1, 2 and 3.", impact = "Higher values give back more.")
    double[] returnByLevel = {0.3D, 0.4D, 0.5D};
    @ConfigDoc(value = "Share added while you hold Titan Fists, which took in Iron Fists, at levels 1, 2 and 3.", impact = "Higher values reward strong fists more.")
    double[] ironFistsByLevel = {0.1D, 0.15D, 0.25D};
    @ConfigDoc(value = "How far a punch reaches a dropped item, in blocks.", impact = "Higher values reach items farther away.")
    double reach = 3.5D;

    public Config() {
      cooldownMillisByLevel = new long[]{500L, 500L, 500L};
    }
  }
}
