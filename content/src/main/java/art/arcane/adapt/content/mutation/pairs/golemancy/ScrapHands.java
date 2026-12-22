package art.arcane.adapt.content.mutation.pairs.golemancy;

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
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.crafting.CraftingDeconstruction;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.TargetRules;
import art.arcane.adapt.content.skill.GolemancyDeclarations;
import art.arcane.adapt.platform.entity.EquipmentSlot;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.recipe.RecipeView;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Golemancy leading Crafting, second ability: a golem's punch can tear one piece of gear off a mob, the held weapon
 * first, then the armour from the head down. The piece is destroyed; on a natural mob its main crafting ingredient
 * drops as Deconstruction would give it.
 */
public final class ScrapHands extends PairAbility<ScrapHands.Config> {
  private static final EquipmentSlot[] ARMOR = {EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET};
  private final Map<UUID, Run> runs = new ConcurrentHashMap<>();

  public ScrapHands(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("chainmail_helmet"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().chanceByLevel, level), 0), 1);
    statLore(v, Format.f(getConfig().forcedHit, 0), 2);
    statLore(v, Format.pc(byLevel(getConfig().salvageByLevel, level), 0), 3);
  }

  @Override
  public boolean paysOut() {
    return true;
  }

  @Override
  public void unregister() {
    runs.clear();
    super.unregister();
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDamageByEntityEvent e) {
    Golems.Hit hit = Golems.hit(e, true);
    if (hit == null || !(hit.other() instanceof LivingRef mob) || hit.other() instanceof PlayerRef || mob.tameOwner() != null
        || TargetRules.isBoss(mob) || TargetRules.claimed(mob)) {
      return;
    }
    PlayerRef owner = hit.owner();
    int level = getActiveLevel(owner);
    if (level <= 0 || !requirementsMet(owner) || !TargetRules.harmable(this, owner, mob)) {
      return;
    }
    EquipmentSlot slot = nextPiece(mob);
    if (slot == null || !torn(mob, level)) {
      return;
    }
    ItemRef piece = mob.equipment(slot).copy();
    mob.setEquipment(slot, null);
    mob.setEquipmentDropChance(slot, 0F);
    show(owner, hit.body(), mob, piece);
    fire(owner, mob, mob.location(), false, piece);
  }

  /** Counts the hit on the mob; true on a lucky roll or on the forced hit, which starts the count again. */
  private boolean torn(LivingRef mob, int level) {
    long now = System.currentTimeMillis();
    Run run = runs.get(mob.uuid());
    int count = run == null || now - run.since() > getConfig().hitWindowMillis ? 1 : run.count() + 1;
    boolean tear = count >= getConfig().forcedHit || ThreadLocalRandom.current().nextDouble() < byLevel(getConfig().chanceByLevel, level);
    if (tear) {
      runs.remove(mob.uuid());
    } else {
      runs.put(mob.uuid(), new Run(count, now));
    }
    if (runs.size() > 256) {
      runs.values().removeIf((Run old) -> now - old.since() > getConfig().hitWindowMillis);
    }
    return tear;
  }

  /** The held weapon when the mob's kind may lose it, then helmet, chestplate, leggings and boots; null when bare. */
  private @Nullable EquipmentSlot nextPiece(LivingRef mob) {
    ItemRef held = mob.equipment(EquipmentSlot.MAIN_HAND);
    if (held != null && !held.isEmpty() && weapon(held.type()) && !getConfig().keepWeaponTypes.contains(mob.type().path())) {
      return EquipmentSlot.MAIN_HAND;
    }
    for (EquipmentSlot slot : ARMOR) {
      ItemRef worn = mob.equipment(slot);
      if (worn != null && !worn.isEmpty()) {
        return slot;
      }
    }
    return null;
  }

  private boolean weapon(Id type) {
    String path = type.path();
    for (String name : getConfig().weaponOrder) {
      if (name.startsWith("_") ? path.endsWith(name) : path.equals(name)) {
        return true;
      }
    }
    return false;
  }

  /** The engine runs this only for natural mobs: the torn piece's main ingredient drops at the mob's feet. */
  @Override
  public Outcome run(BlockUse use) {
    ItemRef piece = context(ItemRef.class);
    LivingRef mob = use.target();
    if (piece == null || mob == null) {
      return Outcome.MISSED;
    }
    List<ItemRef> salvage = salvage(piece, byLevel(getConfig().salvageByLevel, use.level()));
    Loc feet = mob.location();
    for (ItemRef item : salvage) {
      feet.world().dropItem(feet.position(), item);
    }
    return salvage.isEmpty() ? Outcome.MISSED : Outcome.QUIET;
  }

  /** Deconstruction's offering for the piece through its reversible recipe, scaled by {@code share}. */
  static List<ItemRef> salvage(ItemRef piece, double share) {
    ItemRef plain = AdaptApi.platform().host().items().create(piece.type(), 1);
    for (RecipeView recipe : AdaptApi.platform().recipes().recipesFor(plain)) {
      if (!CraftingDeconstruction.reversible(recipe)) {
        continue;
      }
      List<ItemRef> scaled = new ArrayList<>();
      for (ItemRef offered : CraftingDeconstruction.getDeconstructionOfferings(plain, recipe)) {
        int amount = (int) Math.floor(offered.amount() * share);
        if (amount > 0) {
          scaled.add(offered.copyWithAmount(amount));
        }
      }
      if (!scaled.isEmpty()) {
        return scaled;
      }
    }
    return List.of();
  }

  /** The piece flies off the mob away from the golem and breaks in the air. */
  private void show(PlayerRef owner, MobRef golem, LivingRef mob, ItemRef piece) {
    Loc contact = mob.location().add(0D, mob.height() * 0.8D, 0D);
    Vec3 away = mob.location().position().subtract(golem.location().position()).withY(0D);
    Vec3 fling = away.lengthSquared() < 1.0E-6D ? new Vec3(0D, 0.6D, 0D) : away.normalize().multiply(0.9D).add(0D, 0.6D, 0D);
    cue(contact, new FxCue(GolemancyDeclarations.CUE_SCRAP_HANDS, FxArgs.builder().id("item", piece.type()).vector("fling", fling).build()),
        FxPriority.COMBAT, FxKind.AESTHETIC, owner, (FxEmitter fx) -> fx.particle(Particles.itemCrack(piece), 8, fling.x(), fling.y(), fling.z(), 0.15D, 0.08D)
            .sound(Sounds.ENTITY_ITEM_BREAK, 0.7F, 1F));
  }

  private record Run(int count, long since) {
  }

  @ConfigDescription("Golem punches tear weapons and armour off mobs; torn gear from natural mobs salvages into its main crafting material.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Chance a golem's punch tears off a piece at levels 1, 2 and 3.", impact = "Higher values strip mobs sooner.")
    double[] chanceByLevel = {0.2D, 0.3D, 0.4D};
    @ConfigDoc(value = "Punches on one mob within the window that always tear a piece.", impact = "Lower values make the tear certain sooner.")
    int forcedHit = 3;
    @ConfigDoc(value = "Milliseconds a mob's punch count lasts after its last punch.", impact = "Higher values forgive slower punches.")
    long hitWindowMillis = 10_000L;
    @ConfigDoc(value = "Share of Deconstruction's salvage a torn piece drops at levels 1, 2 and 3.", impact = "Higher values drop more material.")
    double[] salvageByLevel = {0.5D, 0.75D, 1D};
    @ConfigDoc(value = "Held items torn first: an item id path, or a suffix starting with an underscore.", impact = "Add names to disarm more kinds of weapon.")
    List<String> weaponOrder = new ArrayList<>(List.of("bow", "crossbow", "trident", "_sword", "_axe"));
    @ConfigDoc(value = "Mob kinds whose held weapon is part of what they are and is never torn.", impact = "Remove a kind to let golems disarm it.")
    List<String> keepWeaponTypes = new ArrayList<>(List.of("piglin_brute"));
  }
}
