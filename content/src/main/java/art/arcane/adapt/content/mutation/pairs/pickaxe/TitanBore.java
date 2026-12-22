package art.arcane.adapt.content.mutation.pairs.pickaxe;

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
import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.content.adaptation.kinetics.KineticsMassShift;
import art.arcane.adapt.content.adaptation.pickaxe.upgraded.Earthshaker;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.PickaxesDeclarations;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.block.BlockDamageEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.BlockRef;
import org.jetbrains.annotations.Nullable;

import java.util.Map;
import java.util.UUID;

/**
 * Pickaxes leading Kinetics, third ability: Mass Shift sets the size of Earthshaker's bore. A Titan bores a wide face
 * at Earthshaker's deepslate speed on every block; a Pocket bores a narrow drill and mines blocks in a one block high
 * gap faster.
 */
public final class TitanBore extends PairAbility<TitanBore.Config> {
  private static final String SLOT = "titan-bore";
  private static final Id STONE = Id.minecraft("stone");
  private static final Id STONE_BREAK = Id.minecraft("block.stone.break");
  private static final float TITAN_PITCH = 0.6F;
  private static final float POCKET_PITCH = 1.5F;
  private final DigSpeed speed = new DigSpeed(this, SLOT, playerState());
  private final Map<UUID, Id> hosts = playerState();
  private Subscription shaping = Subscription.NONE;
  private Subscription bored = Subscription.NONE;

  public TitanBore(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("deepslate_tile_wall"));
    requires(KineticsMassShift.ID, PickaxeSignals.EARTHSHAKER);
  }

  @Override
  protected void onRuntimeActivated() {
    shaping.cancel();
    bored.cancel();
    shaping = Earthshaker.shapeFace(this::face);
    bored = Earthshaker.onBored(this::on);
  }

  @Override
  public void unregister() {
    shaping.cancel();
    bored.cancel();
    shaping = Subscription.NONE;
    bored = Subscription.NONE;
    super.unregister();
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    Config c = getConfig();
    statLore(v, byLevel(c.titanWidthByLevel, level) + "x" + byLevel(c.titanHeightByLevel, level), 1);
  }

  private int form(PlayerRef player) {
    KineticsMassShift shift = PairAbility.owned(KineticsMassShift.ID, KineticsMassShift.class);
    return shift == null ? KineticsMassShift.FORM_NORMAL : shift.form(player);
  }

  private boolean working(PlayerRef player) {
    return getActiveLevel(player) > 0 && requirementsMet(player) && ItemKinds.isPickaxe(player.inventory().mainHand());
  }

  /** The face this bore cuts in the player's form, or null in normal form to leave Earthshaker's 3 by 3. */
  private Earthshaker.@Nullable Face face(PlayerRef player, BlockRef origin) {
    if (!player.isSneaking() || !working(player)) {
      return null;
    }
    int form = form(player);
    int level = getActiveLevel(player);
    Config c = getConfig();
    if (form == KineticsMassShift.FORM_TITAN) {
      hosts.put(player.uuid(), origin.type());
      return new Earthshaker.Face(Math.max(1, byLevel(c.titanWidthByLevel, level)),
          Math.max(1, byLevel(c.titanHeightByLevel, level)), 1, true);
    }
    if (form == KineticsMassShift.FORM_POCKET) {
      hosts.put(player.uuid(), origin.type());
      return new Earthshaker.Face(1, 1, Math.max(1, c.pocketDrillDepth), false);
    }
    return null;
  }

  private void on(Earthshaker.Bore bore) {
    PlayerRef player = bore.player();
    if (working(player) && form(player) != KineticsMassShift.FORM_NORMAL) {
      fire(player, null, bore.origin().location(), false, bore);
    }
  }

  @ReceiveCancelledEvents
  @Handle(priority = EventPriority.HIGHEST, ignoreCancelled = false)
  public void on(BlockDamageEvent e) {
    PlayerRef player = e.player();
    if (form(player) != KineticsMassShift.FORM_POCKET || !working(player) || !crawling(player)
        || !player.hasAttribute(Attributes.BLOCK_BREAK_SPEED)) {
      speed.end(player);
      return;
    }
    fire(player, null, e.block().location(), false, new Crawl(e.block()));
  }

  /** Whether the player stands in a one block high gap: solid rock directly over the feet. */
  private static boolean crawling(PlayerRef player) {
    Loc feet = player.location();
    return player.world().blockAt(feet.blockX(), feet.blockY() + 1, feet.blockZ()).isSolid();
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    if (context(Crawl.class) != null) {
      speed.apply(player, byLevel(getConfig().pocketSpeedByLevel, use.level()), Math.max(1, getConfig().speedTicks));
      return Outcome.QUIET;
    }
    Earthshaker.Bore bore = context(Earthshaker.Bore.class);
    if (bore == null) {
      return Outcome.MISSED;
    }
    boolean titan = form(player) == KineticsMassShift.FORM_TITAN;
    Id host = hosts.getOrDefault(player.uuid(), STONE);
    Vec3 direction = bore.direction();
    int width = titan ? byLevel(getConfig().titanWidthByLevel, use.level()) : 1;
    int height = titan ? byLevel(getConfig().titanHeightByLevel, use.level()) : 1;
    float pitch = titan ? TITAN_PITCH : POCKET_PITCH;
    cue(bore.origin().center(), new FxCue(PickaxesDeclarations.CUE_TITAN_BORE, FxArgs.builder()
            .flag("titan", titan).integer("width", width).integer("height", height).id("block", host)
            .vector("direction", direction).build()),
        FxPriority.GAMEPLAY, FxKind.AESTHETIC, player, (FxEmitter fx) -> fx
            .particle(Particles.blockCrack(bore.origin().state()), 8, 0D, 0D, 0D, 0.2D * Math.max(width, height), 0.08D)
            .dustBurst(SkillMaterial.PICKAXE_STONE, 4 + width, 0.3D * width, 0.8F)
            .sound(STONE_BREAK, 0.7F, pitch));
    return bore.broken().isEmpty() ? Outcome.MISSED : Outcome.QUIET;
  }

  /** A block the player started digging while crawling. */
  record Crawl(BlockRef block) {
  }

  @ConfigDescription("Mass Shift sizes Earthshaker's bore: a wide face in Titan form, a narrow drill and faster crawlways in Pocket form.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Titan bore face width at levels 1, 2 and 3, in blocks.", impact = "Higher values cut a wider hall.")
    int[] titanWidthByLevel = {5, 5, 5};
    @ConfigDoc(value = "Titan bore face height at levels 1, 2 and 3, in blocks.", impact = "Higher values cut a taller hall.")
    int[] titanHeightByLevel = {3, 5, 5};
    @ConfigDoc(value = "Extra break speed in a one block high gap in Pocket form at levels 1, 2 and 3.", impact = "Higher values tear through crawlways faster.")
    double[] pocketSpeedByLevel = {0.5D, 0.75D, 1D};
    @ConfigDoc(value = "Blocks deep the Pocket drill bores.", impact = "Higher values drill deeper per swing.")
    int pocketDrillDepth = 3;
    @ConfigDoc(value = "Ticks the Pocket speed lasts after you start on a block.", impact = "Higher values cover slower breaks.")
    int speedTicks = 60;
  }
}
