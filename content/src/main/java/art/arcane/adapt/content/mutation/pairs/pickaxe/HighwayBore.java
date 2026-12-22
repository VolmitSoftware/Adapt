package art.arcane.adapt.content.mutation.pairs.pickaxe;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.attribute.Attributes;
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
import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.nether.NetherNetherrackMason;
import art.arcane.adapt.content.adaptation.pickaxe.upgraded.Earthshaker;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.PickaxesDeclarations;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.block.BlockDamageEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.world.BlockRef;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Pickaxes leading Nether, first ability: Earthshaker bores the Nether's stone, nether stone mines at a multiple of
 * Netherrack Mason's speed, and lava touching a bore turns to obsidian, with a deeper seal behind the walls at level 3.
 */
public final class HighwayBore extends PairAbility<HighwayBore.Config> {
  static final Set<Id> NETHER_STONE = Set.of(Id.minecraft("netherrack"), Id.minecraft("basalt"),
      Id.minecraft("polished_basalt"), Id.minecraft("smooth_basalt"), Id.minecraft("blackstone"));
  static final Set<Id> BORE_LIST = boreList();
  private static final Id OBSIDIAN = Id.minecraft("obsidian");
  private static final Id BLACKSTONE = Id.minecraft("blackstone");
  private static final Id LAVA = Id.minecraft("lava");
  private static final Id HISS = Id.minecraft("block.lava.extinguish");
  private static final String SLOT = "highway-bore";
  private static final String SOURCE_LEVEL = "0";

  private final DigSpeed speed = new DigSpeed(this, SLOT, playerState());
  private final Map<UUID, Id> hosts = playerState();
  private Subscription listing = Subscription.NONE;
  private Subscription shaping = Subscription.NONE;
  private Subscription bored = Subscription.NONE;

  public HighwayBore(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("netherrack"));
    requires(PickaxeSignals.EARTHSHAKER, NetherNetherrackMason.ID);
  }

  private static Set<Id> boreList() {
    Set<Id> list = new LinkedHashSet<>(NETHER_STONE);
    for (String name : List.of("soul_sand", "soul_soil", "magma_block", "nether_gold_ore", "nether_quartz_ore")) {
      list.add(Id.minecraft(name));
    }
    return Set.copyOf(list);
  }

  @Override
  protected void onRuntimeActivated() {
    cancelHooks();
    listing = Earthshaker.addBoreable((PlayerRef player, Id type) -> BORE_LIST.contains(type) && working(player));
    shaping = Earthshaker.shapeFace(this::host);
    bored = Earthshaker.onBored(this::on);
  }

  @Override
  public void unregister() {
    cancelHooks();
    super.unregister();
  }

  private void cancelHooks() {
    listing.cancel();
    shaping.cancel();
    bored.cancel();
    listing = Subscription.NONE;
    shaping = Subscription.NONE;
    bored = Subscription.NONE;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().speedMultiplierByLevel, level), 1) + "x", 1);
    statLore(v, byLevel(getConfig().sealDepthByLevel, level), 2);
  }

  @Override
  public boolean quietVoice() {
    return true;
  }

  private boolean working(PlayerRef player) {
    return getActiveLevel(player) > 0 && requirementsMet(player) && ItemKinds.isPickaxe(player.inventory().mainHand());
  }

  /** Notes the block a bore starts in; never shapes the face, which stays Earthshaker's 3 by 3. */
  private Earthshaker.@Nullable Face host(PlayerRef player, BlockRef origin) {
    if (player.isSneaking() && working(player)) {
      hosts.put(player.uuid(), origin.type());
    }
    return null;
  }

  @ReceiveCancelledEvents
  @Handle(priority = EventPriority.HIGHEST, ignoreCancelled = false)
  public void on(BlockDamageEvent e) {
    PlayerRef player = e.player();
    Id type = e.block().type();
    NetherNetherrackMason mason = PairAbility.owned(NetherNetherrackMason.ID, NetherNetherrackMason.class);
    double share = mason == null || !NETHER_STONE.contains(type) || !working(player)
        ? 0D : mason.speedBonus(player, type);
    if (share <= 0D || !player.hasAttribute(Attributes.BLOCK_BREAK_SPEED)) {
      speed.end(player);
      return;
    }
    speed.apply(player, share * byLevel(getConfig().speedMultiplierByLevel, getActiveLevel(player)),
        Math.max(1, getConfig().speedTicks));
  }

  private void on(Earthshaker.Bore bore) {
    PlayerRef player = bore.player();
    Id host = hosts.remove(player.uuid());
    if (host != null && BORE_LIST.contains(host) && working(player)) {
      fire(player, null, bore.origin().location(), false, new Opened(bore, host));
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    Opened opened = context(Opened.class);
    if (opened == null) {
      return Outcome.MISSED;
    }
    PlayerRef player = use.player();
    Earthshaker.Bore bore = opened.bore();
    int sealed = seal(player, bore, byLevel(getConfig().sealDepthByLevel, use.level()));
    cue(bore.origin().center(), new FxCue(PickaxesDeclarations.CUE_HIGHWAY_BORE, FxArgs.builder()
            .id("block", opened.host()).vector("direction", bore.direction()).integer("sealed", sealed).build()),
        FxPriority.GAMEPLAY, FxKind.AESTHETIC, player, (FxEmitter fx) -> {
          fx.particle(Particles.blockCrack(bore.origin().state()), 6, 0D, 0D, 0D, 0.4D, 0.05D)
              .particle(Particles.FLAME, 4, 0D, 0.2D, 0D, 0.3D, 0.02D);
          if (sealed > 0) {
            fx.sound(HISS, 0.7F, 1.0F);
          }
        });
    return Outcome.QUIET;
  }

  /**
   * Turns lava touching the bore into obsidian, closest blocks first and no more than the cap: sources at every
   * depth, flowing lava into blackstone from the configured depth. Returns how many blocks it sealed.
   */
  private int seal(PlayerRef player, Earthshaker.Bore bore, int depth) {
    Config c = getConfig();
    List<BlockRef> opened = new ArrayList<>(bore.broken().size() + 1);
    opened.add(bore.origin());
    opened.addAll(bore.broken());
    int sealed = 0;
    Set<BlockRef> seen = new LinkedHashSet<>(opened);
    for (int reach = 1; reach <= depth && sealed < c.sealCapPerBore; reach++) {
      for (BlockRef cell : opened) {
        for (int dx = -reach; dx <= reach && sealed < c.sealCapPerBore; dx++) {
          for (int dy = -reach; dy <= reach && sealed < c.sealCapPerBore; dy++) {
            for (int dz = -reach; dz <= reach && sealed < c.sealCapPerBore; dz++) {
              if (Math.abs(dx) + Math.abs(dy) + Math.abs(dz) != reach) {
                continue;
              }
              BlockRef next = cell.relative(dx, dy, dz);
              if (seen.add(next) && seal(player, next, reach)) {
                sealed++;
              }
            }
          }
        }
      }
    }
    return sealed;
  }

  private boolean seal(PlayerRef player, BlockRef lava, int reach) {
    if (!LAVA.equals(lava.type()) || !AdaptApi.scheduler().owns(lava.location())
        || !canBlockPlace(player, lava.location())) {
      return false;
    }
    if (SOURCE_LEVEL.equals(lava.state().property("level"))) {
      lava.setType(OBSIDIAN, true);
      return true;
    }
    if (reach >= getConfig().flowSealDepth) {
      lava.setType(BLACKSTONE, true);
      return true;
    }
    return false;
  }

  /** A finished bore through nether stone and the block it started in. */
  record Opened(Earthshaker.Bore bore, Id host) {
  }

  @ConfigDescription("Earthshaker bores nether stone, nether stone mines faster, and lava touching the bore turns to obsidian.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Times Netherrack Mason's speed bonus the bore adds on nether stone at levels 1, 2 and 3.", impact = "Higher values mine netherrack, basalt and blackstone faster.")
    double[] speedMultiplierByLevel = {1D, 1.5D, 2D};
    @ConfigDoc(value = "Blocks behind the bored face lava is sealed at levels 1, 2 and 3.", impact = "Higher values seal lava farther from the tunnel.")
    int[] sealDepthByLevel = {1, 1, 2};
    @ConfigDoc(value = "Most lava blocks one bore seals.", impact = "Higher values seal bigger lakes at once; lower values leave more lava.")
    int sealCapPerBore = 16;
    @ConfigDoc(value = "Distance from the bored face from which flowing lava turns to blackstone instead of being left to drain.", impact = "Lower values seal flows nearer the tunnel.")
    int flowSealDepth = 2;
    @ConfigDoc(value = "Ticks the nether stone speed lasts after you start on a block.", impact = "Higher values cover slower breaks.")
    int speedTicks = 40;
  }
}
