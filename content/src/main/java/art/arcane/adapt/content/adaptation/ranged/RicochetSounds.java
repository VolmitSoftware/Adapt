package art.arcane.adapt.content.adaptation.ranged;

import art.arcane.adapt.platform.value.Id;

import java.util.List;

/**
 * The vanilla hit sound of a struck block, read from its name: the sound group a bounce off that block makes on every
 * server and client. Every id exists from 1.20.1 on; anything unnamed rings as stone.
 */
final class RicochetSounds {
  static final Id STONE = Id.minecraft("block.stone.hit");
  private static final List<Rule> RULES = List.of(
      new Rule(Id.minecraft("block.deepslate_bricks.hit"), "deepslate_brick", "deepslate_tile"),
      new Rule(Id.minecraft("block.deepslate.hit"), "deepslate"),
      new Rule(STONE, "sandstone", "_ore", "ender_chest"),
      new Rule(Id.minecraft("block.grass.hit"), "leaves"),
      new Rule(Id.minecraft("block.tuff.hit"), "tuff"),
      new Rule(Id.minecraft("block.copper.hit"), "copper"),
      new Rule(Id.minecraft("block.glass.hit"), "glass", "ice", "sea_lantern", "beacon"),
      new Rule(Id.minecraft("block.metal.hit"), "iron_block", "iron_bars", "iron_door", "iron_trapdoor", "gold_block", "anvil", "chain", "lantern", "cauldron", "hopper"),
      new Rule(Id.minecraft("block.amethyst_block.hit"), "amethyst"),
      new Rule(Id.minecraft("block.nether_bricks.hit"), "nether_brick"),
      new Rule(Id.minecraft("block.netherrack.hit"), "netherrack"),
      new Rule(Id.minecraft("block.basalt.hit"), "basalt"),
      new Rule(Id.minecraft("block.mud_bricks.hit"), "mud_brick"),
      new Rule(Id.minecraft("block.mud.hit"), "mud"),
      new Rule(Id.minecraft("block.bamboo_wood.hit"), "bamboo"),
      new Rule(Id.minecraft("block.cherry_wood.hit"), "cherry"),
      new Rule(Id.minecraft("block.nether_wood.hit"), "crimson", "warped"),
      new Rule(Id.minecraft("block.wood.hit"), "planks", "_log", "_wood", "oak", "spruce", "birch", "jungle", "acacia",
          "mangrove", "barrel", "chest", "bookshelf", "crafting_table", "_door", "fence", "trapdoor"),
      new Rule(Id.minecraft("block.wool.hit"), "wool", "carpet"),
      new Rule(Id.minecraft("block.sand.hit"), "sand"),
      new Rule(Id.minecraft("block.gravel.hit"), "gravel", "clay"),
      new Rule(Id.minecraft("block.rooted_dirt.hit"), "rooted_dirt"),
      new Rule(Id.minecraft("block.grass.hit"), "grass", "dirt", "podzol", "mycelium", "farmland", "leaves", "hay"),
      new Rule(Id.minecraft("block.snow.hit"), "snow"),
      new Rule(Id.minecraft("block.bone_block.hit"), "bone_block"));

  private RicochetSounds() {
  }

  /** The hit sound a bounce off {@code block} makes. */
  static Id hit(Id block) {
    String path = block.path();
    for (Rule rule : RULES) {
      for (String part : rule.parts()) {
        if (path.contains(part)) {
          return rule.sound();
        }
      }
    }
    return STONE;
  }

  private record Rule(Id sound, String... parts) {
  }
}
