package art.arcane.adapt.content.skill;

import art.arcane.adapt.content.adaptation.crafting.upgraded.ArtisansLedger;
import art.arcane.adapt.content.mutation.signature.PrefabCrate;
import art.arcane.adapt.api.viewer.LayerLook;
import art.arcane.adapt.api.declare.CustomMenu;
import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.declare.CueSource;
import art.arcane.adapt.api.declare.CustomBlock;
import art.arcane.adapt.api.declare.Declarations;
import art.arcane.adapt.api.declare.ItemComponent;
import art.arcane.adapt.api.declare.SkillPalette;
import art.arcane.adapt.api.declare.SoundDefinition;
import art.arcane.adapt.api.input.Binding;
import art.arcane.adapt.api.input.VanillaAction;
import art.arcane.adapt.api.item.CustomItem;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.text.Text;
import art.arcane.adapt.content.adaptation.crafting.CraftingPairCues;
import art.arcane.adapt.content.adaptation.sword.SwordsKernels;
import art.arcane.adapt.content.declare.AdaptIds;
import art.arcane.adapt.content.item.BackpackItem;
import art.arcane.adapt.platform.data.DataCodec;
import art.arcane.adapt.platform.data.DataCodecs;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;

import java.util.List;

/** What Crafting declares: its bindings, kernels, cues, sounds, palette and registered things. */
public final class CraftingDeclarations {
  /** A masterwork roll: bonus durability, the edge flag, and how many times it was reforged. */
  public record Masterwork(int durability, boolean edge, int reforges) {
  }

  public static final DataCodec<Masterwork> MASTERWORK_CODEC = DataCodecs.map(DataCodecs.INT_ARRAY,
      (Masterwork roll) -> new int[] {roll.durability(), roll.edge() ? 1 : 0, roll.reforges()},
      (int[] stored) -> stored.length < 3 ? null : new Masterwork(stored[0], stored[1] != 0, stored[2]));

  public static final ItemComponent.Definition<Masterwork> MASTERWORK =
      ItemComponent.of(AdaptIds.Components.MASTERWORK, MASTERWORK_CODEC);

  /** Air Rations: a meal made from fish, worn as a component where the server registers it. */
  public static final ItemComponent.Definition<Byte> SEA_RATION =
      ItemComponent.of(Id.adapt("sea_ration"), DataCodecs.BYTE);

  /** Trophy Forging: the species a weapon was forged against, named in its tooltip. */
  public static final ItemComponent.Definition<String> TROPHY_FORGED = ItemComponent.of(Id.adapt("trophy_forged"),
      DataCodecs.STRING, (String species) -> List.of("<red>" + Text.key("adapt.mutated.signature.crafting.hunter.first.name").resolve()
          + ":</red> <gray>" + Format.capitalizeWords(Id.parse(species).path().replace('_', ' ')) + "</gray>"));

  public static final CustomItem.Definition<CustomItem.Plain> CHISEL =
      CustomItem.builder(AdaptIds.Items.CHISEL, Id.minecraft("flint")).maxStackSize(1).build();
  public static final CustomItem.Definition<CustomItem.Plain> COLLAR =
      CustomItem.builder(AdaptIds.Items.COLLAR, Id.minecraft("leather")).maxStackSize(1).build();
  public static final CustomItem.Definition<CustomItem.Plain> HAND_WRAPS =
      CustomItem.builder(AdaptIds.Items.HAND_WRAPS, Id.minecraft("leather")).maxStackSize(1).build();
  public static final CustomBlock.Definition<CustomBlock.Plain> PREFAB_CRATE =
      CustomBlock.builder(AdaptIds.Blocks.PREFAB_CRATE, Id.minecraft("chest")).state("open", 2).build();

  public static final SoundDefinition DECONSTRUCT_SOUND =
      new SoundDefinition(AdaptIds.Sounds.CRAFTING_DECONSTRUCT, Id.minecraft("entity.sheep.shear"));

  /** Cues. */
  public static final Id CUE_DECONSTRUCT = cue("deconstruct");
  public static final Id CUE_COMPACT = cue("compact");
  public static final Id CUE_REFORGE = cue("reforge");
  public static final Id CUE_PREFAB_CRATE = cue("prefab_crate");
  public static final Id CUE_STATION = cue("station");
  public static final Id CUE_GUST_BURST = cue("gust_burst");
  public static final Id CUE_SHIELD_CLANG = cue("shield_clang");
  public static final Id CUE_RIFT_RIPPLE = cue("rift_ripple");
  public static final Id CUE_CLOCK_RING = cue("clock_ring");
  public static final Id CUE_SKULL_TRAIL = cue("skull_trail");
  public static final Id CUE_CHISEL = cue("chisel");
  public static final Id CUE_BACKPACK_OPEN = cue("backpack_open");
  public static final Id CUE_BACKPACK_CLOSE = cue("backpack_close");
  public static final Id CUE_BACKPACK_INSERT = cue("backpack_insert");
  public static final SoundDefinition BACKPACK_OPEN_SOUND =
      new SoundDefinition(Id.adapt("crafting.backpack_open"), Id.minecraft("item.bundle.drop_contents"));
  public static final SoundDefinition BACKPACK_CLOSE_SOUND =
      new SoundDefinition(Id.adapt("crafting.backpack_close"), Id.minecraft("item.armor.equip_leather"));
  public static final SoundDefinition BACKPACK_INSERT_SOUND =
      new SoundDefinition(Id.adapt("crafting.backpack_insert"), Id.minecraft("item.bundle.insert"));

  /** Static layers. */
  public static final Id LAYER_BACKPACK = LayerLook.declare(layer("backpack"), LayerLook.item(LayerLook.Anchor.BACK));
  public static final Id LAYER_HELD_STATION = LayerLook.declare(layer("held_station"), LayerLook.item(LayerLook.Anchor.CHEST));
  public static final Id LAYER_HAND_WRAPS = LayerLook.declare(layer("hand_wraps"), LayerLook.item(LayerLook.Anchor.HAND));
  public static final Id LAYER_COLLAR = LayerLook.declare(layer("collar"), LayerLook.aura(0x3F5FE0));

  /** Compactor, Unmaker and Charnel Compactor; Swap Hands with Sneak held without the client mod. */
  public static final Binding BIND_COMPACT = bind("compact", VanillaAction.SWAP_HANDS, Id.adapt("crafting/compactor"),
      Id.adapt("crafting/upgrade/unmaker"), BindingOwners.pair("crafting", "tragoul", AbilitySlot.THIRD));
  public static final Binding BIND_DECONSTRUCTION = bind("deconstruction", VanillaAction.USE,
      Id.adapt("crafting/deconstruction"), BindingOwners.pair("crafting", "chronos", AbilitySlot.FIRST),
      BindingOwners.pair("crafting", "enchanting", AbilitySlot.SECOND),
      BindingOwners.pair("crafting", "discovery", AbilitySlot.THIRD));
  public static final Binding BIND_HEWN_SALVAGE = bind("hewn_salvage", VanillaAction.USE,
      BindingOwners.pair("crafting", "axes", AbilitySlot.FIRST));
  public static final Binding BIND_PORTABLE_STATION = bind("portable_station", VanillaAction.USE,
      Id.adapt("crafting/stations"));
  public static final Binding BIND_PET_RECALL = bind("pet_recall", VanillaAction.USE,
      BindingOwners.pair("crafting", "taming", AbilitySlot.THIRD));
  public static final Binding BIND_POCKET_WHETSTONE = bind("pocket_whetstone", VanillaAction.USE,
      BindingOwners.pair("crafting", "swords", AbilitySlot.SECOND));
  public static final Binding BIND_WALKING_WORKSHOP = bind("walking_workshop", VanillaAction.USE,
      BindingOwners.pair("crafting", "golemancy", AbilitySlot.THIRD));
  /** Server-decided pushes of the acting player: the Hurdle Rails vault and the Rolling Workshop handback. */
  public static final Id KERNEL_PUSH = Id.adapt("crafting/push");

  private CraftingDeclarations() {
  }

  /** The backpack's own menu with {@code rows} rows of slots. */
  public static Id backpackMenu(int rows) {
    return Id.adapt("crafting/backpack_" + rows);
  }

  public static void declare(Declarations declarations) {
    declarations.item(PrefabCrate.Crate.ITEM);
    declarations.item(ArtisansLedger.ITEM);
    CraftingPairCues.declare(declarations);
    declarations.component(MASTERWORK);
    declarations.component(SEA_RATION);
    declarations.component(TROPHY_FORGED);
    declarations.item(CHISEL);
    declarations.item(COLLAR);
    declarations.item(HAND_WRAPS);
    declarations.block(PREFAB_CRATE);
    declarations.sound(DECONSTRUCT_SOUND);
    declarations.sound(BACKPACK_OPEN_SOUND);
    declarations.sound(BACKPACK_CLOSE_SOUND);
    declarations.sound(BACKPACK_INSERT_SOUND);
    declarations.item(BackpackItem.ITEM);
    for (int rows = 1; rows <= 6; rows++) {
      declarations.menu(new CustomMenu(backpackMenu(rows), rows, (ItemRef item) -> !BackpackItem.isBackpack(item)));
    }
    declarations.palette(new SkillPalette(SkillCrafting.ID, List.of(
        swap("crit", "forge_spark"),
        swap("lava", "forge_spark"),
        swap("small_flame", "forge_spark"),
        swap("poof", "sawdust"),
        swap("composter", "sawdust"),
        swap("wax_on", "thread"),
        swap("wax_off", "thread"),
        swap("enchant", "glyph"))));
    for (Id cue : List.of(CUE_DECONSTRUCT, CUE_COMPACT, CUE_REFORGE, CUE_PREFAB_CRATE, CUE_STATION, CUE_GUST_BURST,
        CUE_SHIELD_CLANG, CUE_RIFT_RIPPLE, CUE_CLOCK_RING, CUE_CHISEL)) {
      declarations.cue(cue, CueSource.renderer());
    }
    for (Id cue : List.of(CUE_SKULL_TRAIL, CUE_BACKPACK_OPEN, CUE_BACKPACK_CLOSE, CUE_BACKPACK_INSERT)) {
      declarations.cue(cue, CueSource.data());
    }
    for (Binding binding : List.of(BIND_COMPACT, BIND_DECONSTRUCTION, BIND_HEWN_SALVAGE, BIND_PORTABLE_STATION,
        BIND_PET_RECALL, BIND_POCKET_WHETSTONE, BIND_WALKING_WORKSHOP)) {
      declarations.binding(binding);
    }
    declarations.motion(KERNEL_PUSH, SwordsKernels.queued(null));
  }

  /** A stack of the registered item where declared content is registered, else of {@code base} as today. */
  public static ItemRef stack(CustomItem.Definition<?> registered, Id base) {
    return Declarations.registered() ? registered.create(1)
        : AdaptApi.platform().host().items().create(base, 1);
  }

  private static Binding bind(String name, VanillaAction action, Id... owners) {
    Binding.Builder builder = Binding.builder(Id.adapt("crafting/" + name), action).category(SkillCrafting.ID);
    for (Id owner : owners) {
      builder.owner(owner);
    }
    return builder.build();
  }

  private static Id cue(String name) {
    return Id.adapt("crafting/" + name);
  }

  private static Id layer(String name) {
    return Id.adapt("crafting/" + name);
  }

  private static SkillPalette.Swap swap(String vanilla, String particle) {
    return new SkillPalette.Swap(Id.minecraft(vanilla), Id.adapt(particle), null);
  }
}
