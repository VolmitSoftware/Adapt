package art.arcane.adapt.content.mutation.pairs.agility;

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
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.herbalism.HerbalismBeeShepherd;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.api.xp.XpProvenance;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.PlayerMoveEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.platform.world.WorldRef;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Agility leading Herbalism, first ability: sprinting on foot through wild grass, flowers, leaves, vines and berry
 * bushes feeds you a little for each plant you brush, up to a cap a second. Plants are not harmed, placed plants give
 * nothing and each plant feeds you once a minute.
 */
public final class GrazingStride extends PairAbility<GrazingStride.Config> {
  private static final Id CUE = Id.adapt("agility/grazing_stride");
  private static final int MAX_FOOD = 20;
  private static final double BODY_HALF_WIDTH = 0.3D;
  private static final int BODY_ROWS = 2;
  private static final long WINDOW_MILLIS = 1_000L;
  private static final Set<Id> PLANTS = Set.of(Id.minecraft("short_grass"), Id.minecraft("grass"),
      Id.minecraft("tall_grass"), Id.minecraft("fern"), Id.minecraft("large_fern"), Id.minecraft("sweet_berry_bush"),
      Id.minecraft("vine"), Id.minecraft("cave_vines"), Id.minecraft("cave_vines_plant"), Id.minecraft("azalea"),
      Id.minecraft("flowering_azalea"), Id.minecraft("pink_petals"), Id.minecraft("torchflower"),
      Id.minecraft("pitcher_plant"));
  private final Map<UUID, Graze> grazes = playerState();

  public GrazingStride(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("fern"));
  }

  @Override
  public boolean paysOut() {
    return true;
  }

  @Override
  public boolean quietVoice() {
    return true;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(getConfig().foodPerPlant, 1), 1);
    statLore(v, Format.f(byLevel(getConfig().capPerSecondByLevel, level), 1), 2);
    statLore(v, Format.duration(getConfig().rememberMillis, 0), 3);
  }

  /** What one player has grazed: plants by when they last fed them, and the food given in the current second. */
  private static final class Graze {
    private final LinkedHashMap<Long, Long> brushed = new LinkedHashMap<>(16, 0.75F, true);
    private long windowStart = Long.MIN_VALUE / 2L;
    private double windowFood;
    private double owed;
    private int chews;
  }

  /** The plants one move brushed that still have food in them. */
  private record Brush(List<BlockRef> plants) {
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerMoveEvent e) {
    PlayerRef player = e.player();
    if (!e.changedPosition() || !onFoot(player) || !hungry(player) || getActiveLevel(player) <= 0) {
      return;
    }
    Graze graze = grazes.computeIfAbsent(player.uuid(), (UUID id) -> new Graze());
    long now = AdaptApi.clock().millis();
    List<BlockRef> fresh = new ArrayList<>();
    for (BlockRef block : touched(e.to())) {
      Long fedAt = graze.brushed.get(key(block));
      if ((fedAt == null || now - fedAt >= getConfig().rememberMillis) && wild(block)) {
        fresh.add(block);
      }
    }
    if (!fresh.isEmpty()) {
      fire(player, null, player.location(), false, new Brush(fresh));
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    Brush brush = context(Brush.class);
    PlayerRef player = use.player();
    Graze graze = grazes.get(player.uuid());
    if (brush == null || graze == null) {
      return Outcome.MISSED;
    }
    long now = AdaptApi.clock().millis();
    if (now - graze.windowStart >= WINDOW_MILLIS) {
      graze.windowStart = now;
      graze.windowFood = 0D;
    }
    double perPlant = getConfig().foodPerPlant;
    double cap = byLevel(getConfig().capPerSecondByLevel, use.level());
    int eaten = 0;
    for (BlockRef plant : brush.plants()) {
      if (perPlant <= 0D || graze.windowFood + perPlant > cap + 1.0E-6D) {
        break;
      }
      graze.windowFood += perPlant;
      remember(graze, plant, now);
      eaten++;
    }
    if (eaten == 0) {
      return Outcome.MISSED;
    }
    feed(player, graze, eaten);
    addStat(player, "agility.grazing-stride.plants", eaten);
    BlockRef shown = brush.plants().getFirst();
    graze.chews += eaten;
    boolean chew = graze.chews >= getConfig().plantsPerChew;
    if (chew) {
      graze.chews = 0;
    }
    draw(player, shown.type(), eaten, chew);
    return Outcome.QUIET;
  }

  private void feed(PlayerRef player, Graze graze, int eaten) {
    graze.owed += eaten * getConfig().foodPerPlant;
    int whole = (int) Math.floor(graze.owed + 1.0E-6D);
    graze.owed = Math.max(0D, graze.owed - whole);
    int food = Math.min(MAX_FOOD, player.foodLevel() + whole);
    player.setFoodLevel(food);
    float saturation = (float) (player.saturation() + eaten * getConfig().saturationPerPlant);
    player.setSaturation(Math.min(food, saturation));
  }

  private void remember(Graze graze, BlockRef plant, long now) {
    graze.brushed.put(key(plant), now);
    while (graze.brushed.size() > getConfig().rememberedPlants) {
      Long eldest = graze.brushed.keySet().iterator().next();
      graze.brushed.remove(eldest);
    }
  }

  /** Pollen and a leaf flick at the shins for the mod client; dust and leaf crumbs for everyone else. */
  private void draw(PlayerRef player, Id plant, int eaten, boolean chew) {
    Loc shins = player.location().add(0D, getConfig().shinHeight, 0D);
    cue(shins, new FxCue(CUE, AgilityMoves.args(this).id("plant", plant).number("count", eaten).flag("chew", chew)
        .color("pollen", SkillMaterial.HERBALISM_POLLEN).build()), FxPriority.TRAIL, FxKind.AESTHETIC, player,
        (FxEmitter fx) -> {
          fx.particle(Particles.dust(SkillMaterial.HERBALISM_POLLEN, 0.6F), 2 + eaten, 0D, 0D, 0D, 0.25D, 0.02D);
          fx.particle(Particles.dust(SkillMaterial.HERBALISM_LEAF, 0.7F), eaten, 0D, 0D, 0D, 0.2D, 0.02D);
          if (chew) {
            fx.sound(Sounds.ENTITY_GENERIC_EAT, 0.25F, 1.4F);
          }
        });
  }

  /** The blocks the player's body and a hand's width around it pass through, feet and head rows, capped. */
  private List<BlockRef> touched(Loc at) {
    WorldRef world = at.world();
    List<BlockRef> blocks = new ArrayList<>();
    if (world == null) {
      return blocks;
    }
    double half = BODY_HALF_WIDTH + getConfig().brushReach;
    int minX = (int) Math.floor(at.x() - half);
    int maxX = (int) Math.floor(at.x() + half - 1.0E-6D);
    int minZ = (int) Math.floor(at.z() - half);
    int maxZ = (int) Math.floor(at.z() + half - 1.0E-6D);
    int feet = at.blockY();
    int cap = getConfig().blocksPerMove;
    for (int y = feet; y < feet + BODY_ROWS; y++) {
      for (int x = minX; x <= maxX; x++) {
        for (int z = minZ; z <= maxZ; z++) {
          if (blocks.size() >= cap) {
            return blocks;
          }
          blocks.add(world.blockAt(x, y, z));
        }
      }
    }
    return blocks;
  }

  /** A natural plant: grass, ferns, flowers, leaves, vines or berry bushes that no player placed. */
  static boolean plant(Id type) {
    return PLANTS.contains(type) || type.path().endsWith("_leaves") || HerbalismBeeShepherd.isFlower(type);
  }

  private static boolean wild(BlockRef block) {
    return plant(block.type()) && !XpProvenance.wasPlaced(block);
  }

  private static boolean onFoot(PlayerRef player) {
    return player.isSprinting() && !player.isFlying() && !player.isGliding() && !player.isSwimming()
        && player.vehicle() == null;
  }

  private static boolean hungry(PlayerRef player) {
    return player.foodLevel() < MAX_FOOD || player.saturation() < player.foodLevel();
  }

  private static long key(BlockRef block) {
    return ((long) (block.x() & 0x3FFFFFF) << 38) | ((long) (block.z() & 0x3FFFFFF) << 12) | (block.y() & 0xFFFL);
  }

  @ConfigDescription("Sprinting through wild grass, flowers and leaves feeds you a little for each plant you brush.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Hunger points one brushed plant restores.", impact = "Higher values feed you faster per plant.")
    double foodPerPlant = 0.5D;
    @ConfigDoc(value = "Saturation one brushed plant restores.", impact = "Higher values keep you full longer.")
    double saturationPerPlant = 0.5D;
    @ConfigDoc(value = "Most hunger points restored in one second at levels 1, 2 and 3.", impact = "Higher values refill faster in thick meadows.")
    double[] capPerSecondByLevel = {1D, 1.5D, 2D};
    @ConfigDoc(value = "Milliseconds before the same plant can feed you again.", impact = "Lower values let you graze one patch longer.")
    long rememberMillis = 60_000L;
    @ConfigDoc(value = "Most plants remembered per player.", impact = "Higher values remember more of a big meadow.")
    int rememberedPlants = 512;
    @ConfigDoc(value = "Most blocks checked on one move.", impact = "Higher values catch more plants but cost more.")
    int blocksPerMove = 6;
    @ConfigDoc(value = "How far past your body a plant still counts as brushed, in blocks.", impact = "Higher values graze plants further to the side.")
    double brushReach = 0.2D;
    @ConfigDoc(value = "Plants eaten between chewing sounds.", impact = "Higher values chew less often.")
    int plantsPerChew = 3;
    @ConfigDoc(value = "Height above your feet the pollen shows, in blocks.", impact = "Higher values draw it further up the legs.")
    double shinHeight = 0.35D;
  }
}
