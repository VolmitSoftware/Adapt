package art.arcane.adapt.content.mutation.pairs.crafting;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.taming.TamingHealthRegeneration;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.EquipmentSlot;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.inventory.CraftItemEvent;
import art.arcane.adapt.platform.event.inventory.PrepareItemCraftEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import org.jetbrains.annotations.Nullable;

import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.content.adaptation.crafting.CraftingPairCues;

/**
 * Crafting leading Taming, first ability: tack you craft rolls Masterwork, and a hurt pet wearing a Masterwork piece
 * heals an extra share of Tame Regeneration, more often.
 */
public final class FittedTack extends PairAbility<FittedTack.Config> {
  private static final Set<Id> TACK = Set.of(Id.minecraft("saddle"), Id.minecraft("wolf_armor"),
      Id.minecraft("leather_horse_armor"), Id.minecraft("iron_horse_armor"), Id.minecraft("golden_horse_armor"),
      Id.minecraft("diamond_horse_armor"));
  private final BatchRoll rolls = new BatchRoll((PlayerRef player, ItemRef tack) ->
      getActiveLevel(player) > 0 ? Forging.roll(player, tack, 1D, ThreadLocalRandom.current()::nextDouble) : tack);

  public FittedTack(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("saddle"));
    requires(TamingHealthRegeneration.ID);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().healScaleByLevel, level), 2), 1);
  }

  @Override
  public boolean paysOut() {
    return true;
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(CraftItemEvent e) {
    if (TACK.contains(e.currentItem().type()) && getActiveLevel(e.player()) > 0) {
      rolls.craft(e);
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PrepareItemCraftEvent e) {
    rolls.prepare(e);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDamageByEntityEvent e) {
    if (!(e.entity() instanceof LivingRef pet) || pet instanceof PlayerRef || e.finalDamage() <= 0D) {
      return;
    }
    UUID ownerId = pet.tameOwner();
    PlayerRef owner = ownerId == null ? null : AdaptApi.platform().host().player(ownerId);
    if (owner == null || !fitted(pet) || getActiveLevel(owner) <= 0) {
      return;
    }
    fire(owner, null, pet.location(), false, pet);
  }

  @Override
  public Outcome run(BlockUse use) {
    LivingRef pet = context(LivingRef.class);
    TamingHealthRegeneration regeneration = PairAbility.owned(TamingHealthRegeneration.ID, TamingHealthRegeneration.class);
    int regenLevel = regeneration == null ? 0 : Parents.level(use.player(), TamingHealthRegeneration.ID);
    if (pet == null || regenLevel <= 0) {
      return Outcome.MISSED;
    }
    double extra = regeneration.getRegenSpeed(regenLevel) * (byLevel(getConfig().healScaleByLevel, use.level()) - 1D);
    double max = pet.hasAttribute(Attributes.MAX_HEALTH) ? pet.attributeValue(Attributes.MAX_HEALTH) : pet.health();
    double healed = Math.min(max, pet.health() + extra) - pet.health();
    if (healed <= 0D) {
      return Outcome.MISSED;
    }
    pet.setHealth(pet.health() + healed);
    ItemRef body = pet.equipment(EquipmentSlot.BODY);
    ItemRef piece = Forging.isMasterwork(body) ? body : pet.equipment(EquipmentSlot.SADDLE);
    FxArgs.Builder args = FxArgs.builder().number("radius", pet.width() * 0.55D).number("height", pet.height())
        .vector("heading", PairFx.flat(pet.location().direction())).id("species", pet.type());
    if (piece != null && !piece.isEmpty()) {
      args.id("piece", piece.type());
    }
    cue(pet.location().add(0, pet.height() * 0.6D, 0), new FxCue(CraftingPairCues.FITTED_TACK, args.build()),
        FxPriority.AMBIENT, FxKind.AESTHETIC, use.player(),
        (FxEmitter fx) -> fx.particle(Particles.HEART, 1, 0, 0.2D, 0, 0.2D, 0.02D)
            .sound(tackSound(piece == null ? null : piece.type(), pet.type()), 0.3F, 1.3F));
    return Outcome.INSTANT;
  }

  /** The tack's own vanilla sound: horse armour, wolf armour, or the saddle of that animal. */
  static Id tackSound(@Nullable Id piece, Id species) {
    String path = piece == null ? "saddle" : piece.path();
    if (path.endsWith("_horse_armor")) {
      return Id.minecraft("entity.horse.armor");
    }
    if (path.equals("wolf_armor")) {
      return Id.minecraft("item.armor.equip_wolf");
    }
    return switch (species.path()) {
      case "camel" -> Id.minecraft("entity.camel.saddle");
      case "pig" -> Id.minecraft("entity.pig.saddle");
      case "strider" -> Id.minecraft("entity.strider.saddle");
      default -> Id.minecraft("entity.horse.saddle");
    };
  }

  private static boolean fitted(LivingRef pet) {
    return Forging.isMasterwork(pet.equipment(EquipmentSlot.BODY)) || Forging.isMasterwork(pet.equipment(EquipmentSlot.SADDLE));
  }

  @ConfigDescription("Wolf armor, horse armor and saddles you craft roll Masterwork, and pets wearing Masterwork tack heal more from Tame Regeneration.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Tame Regeneration healing times this for a pet in Masterwork tack, at levels 1, 2 and 3.", impact = "Higher values heal fitted pets more.")
    double[] healScaleByLevel = {1.5D, 2D, 3D};

    public Config() {
      cooldownMillisByLevel = new long[]{7000L, 5000L, 3000L};
    }
  }
}
