package art.arcane.adapt.content.mutation.pairs.crafting;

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
import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.text.Text;
import art.arcane.adapt.api.text.TextFormat;
import art.arcane.adapt.content.adaptation.hunter.HunterTrophySkinner;
import art.arcane.adapt.content.adaptation.crafting.CraftingPairCues;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.CraftingDeclarations;
import art.arcane.adapt.platform.data.DataCodecs;
import art.arcane.adapt.platform.data.DataKey;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.EntityDeathEvent;
import art.arcane.adapt.platform.event.entity.EntityShootBowEvent;
import art.arcane.adapt.platform.event.inventory.PrepareItemCraftEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;

import java.util.ArrayList;
import java.util.List;
import java.util.ListIterator;
import java.util.Set;
import org.jetbrains.annotations.Nullable;

/**
 * Crafting leading Hunter, first ability: drops of a Trophy Skinner kill remember the species, and a weapon crafted
 * from them deals more damage to that species.
 */
public final class TrophyForging extends PairAbility<TrophyForging.Config> {
  private static final DataKey<String> TROPHY = DataKey.adapt("trophy_species", DataCodecs.STRING);
  private static final DataKey<String> BANE = DataKey.adapt("trophy_bane", DataCodecs.STRING);
  private static final Set<String> BONE = Set.of("skeleton", "stray", "bogged", "wither_skeleton", "skeleton_horse");
  private static final Set<String> HARD = Set.of("blaze", "breeze", "iron_golem", "snow_golem", "shulker", "vex", "allay",
      "slime", "magma_cube", "creaking");

  public TrophyForging(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("leather"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().bonusByLevel, level), 0), 1);
  }

  @Handle(priority = EventPriority.LOWEST)
  public void on(EntityDeathEvent e) {
    PlayerRef killer = e.killer();
    if (killer == null || e.entity() instanceof PlayerRef || getActiveLevel(killer) <= 0
        || !Parents.learned(killer, HunterTrophySkinner.ID)) {
      return;
    }
    String species = e.entity().type().toString();
    ListIterator<ItemRef> drops = e.drops().listIterator();
    while (drops.hasNext()) {
      ItemRef drop = drops.next();
      if (drop != null && !drop.isEmpty()) {
        drops.set(FoodMarks.marked(drop, TROPHY, species));
      }
    }
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(PrepareItemCraftEvent e) {
    ItemRef weapon = e.result();
    String species = FoodMarks.carried(e.matrix(), TROPHY);
    if (species == null || !isWeapon(weapon) || getActiveLevel(e.player()) <= 0) {
      return;
    }
    ItemRef written = weapon.copy();
    if (CraftingDeclarations.TROPHY_FORGED.write(written, species)) {
      e.setResult(written);
      return;
    }
    ItemRef forged = FoodMarks.marked(weapon, BANE, species);
    List<String> lore = new ArrayList<>(forged.lore());
    lore.add(TextFormat.RED + Text.key(getLocalizationKey() + ".name").resolve() + ": " + TextFormat.GRAY
        + Format.capitalizeWords(Id.parse(species).path().replace('_', ' ')));
    forged.setLore(lore);
    e.setResult(forged);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityShootBowEvent e) {
    String bane = bane(e.bow());
    if (bane != null) {
      e.projectile().data().set(BANE, bane);
    }
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(EntityDamageByEntityEvent e) {
    PlayerRef player;
    String bane;
    if (e.damager() instanceof PlayerRef striker) {
      player = striker;
      bane = bane(striker.inventory().mainHand());
    } else if (e.damager() instanceof ProjectileRef shot && shot.shooter() instanceof PlayerRef shooter) {
      player = shooter;
      String loosed = shot.data().get(BANE);
      bane = loosed != null ? loosed : bane(shot.item());
    } else {
      return;
    }
    if (bane != null && bane.equals(e.entity().type().toString()) && getActiveLevel(player) > 0) {
      fire(player, null, e.entity().location(), false, e);
    }
  }

  /** The mob type a Trophy Forged {@code item} is bane to, or null. */
  private static @Nullable String bane(@Nullable ItemRef item) {
    if (item == null || item.isEmpty()) {
      return null;
    }
    return CraftingDeclarations.TROPHY_FORGED.read(item).orElseGet(() -> item.data().get(BANE));
  }

  @Override
  public Outcome run(BlockUse use) {
    EntityDamageByEntityEvent e = context(EntityDamageByEntityEvent.class);
    if (e == null) {
      return Outcome.MISSED;
    }
    e.setDamage(e.damage() * (1D + byLevel(getConfig().bonusByLevel, use.level())));
    EntityRef target = e.entity();
    Loc contact;
    Vec3 direction;
    if (e.damager() instanceof ProjectileRef shot) {
      contact = shot.location();
      direction = PairFx.flat(shot.velocity());
    } else {
      contact = PairFx.contact(target, e.damager().location(), 0.6D, 0.3D);
      direction = PairFx.flat(target.location().position().subtract(e.damager().location().position()));
    }
    String material = material(target.type());
    cue(contact, new FxCue(CraftingPairCues.TROPHY_FORGED, FxArgs.builder().vector("direction", direction)
        .id("material", Id.adapt(material)).build()), FxPriority.COMBAT, FxKind.AESTHETIC, use.player(),
        (FxEmitter fx) -> fallback(fx, material));
    return Outcome.INSTANT;
  }

  /** The bane's own voice is the nick, so the shared pair sound and gesture stay quiet on every hit. */
  @Override
  public boolean quietVoice() {
    return true;
  }

  /** What the struck body is made of: {@code bone}, {@code hard} (shells, plates, rods, slime) or {@code flesh}. */
  static String material(Id species) {
    if (BONE.contains(species.path())) {
      return "bone";
    }
    return HARD.contains(species.path()) ? "hard" : "flesh";
  }

  private static void fallback(FxEmitter fx, String material) {
    switch (material) {
      case "bone" -> fx.particle(Particles.blockCrack(AdaptApi.platform().host().items().blockState(Id.minecraft("bone_block"))),
          3, 0, 0, 0, 0.08D, 0.05D).sound(Id.minecraft("block.bone_block.hit"), 0.4F, 1.3F);
      case "hard" -> fx.particle(Particles.blockCrack(AdaptApi.platform().host().items().blockState(Id.minecraft("iron_block"))),
          2, 0, 0, 0, 0.08D, 0.05D).sound(Id.minecraft("block.chain.hit"), 0.35F, 1.3F);
      default -> fx.particle(Particles.dust(SkillMaterial.HUNTER_BLOOD, 0.7F), 2, 0, 0, 0, 0.06D, 0D)
          .sound(Id.minecraft("entity.player.attack.nodamage"), 0.35F, 1.3F);
    }
  }

  static boolean isWeapon(ItemRef item) {
    if (item == null || item.isEmpty()) {
      return false;
    }
    String path = item.type().path();
    return path.endsWith("_sword") || path.endsWith("_axe") || path.equals("bow") || path.equals("crossbow")
        || path.equals("trident") || path.equals("mace") || path.endsWith("_spear");
  }

  @ConfigDescription("Drops of a Trophy Skinner kill remember the species, and weapons crafted from them hit that species harder.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Extra damage against the remembered species at levels 1, 2 and 3.", impact = "Higher values make trophy weapons deadlier to their mark.")
    double[] bonusByLevel = {0.2D, 0.35D, 0.5D};
  }
}
