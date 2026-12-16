package art.arcane.adapt.content.mutation.pairs.agility;

import art.arcane.adapt.api.protection.ProtectionProbes;
import art.arcane.adapt.api.world.FlyInPort;
import art.arcane.adapt.api.world.FlyInSpec;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.excavation.ExcavationSoftFall;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.PlayerToggleSneakEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.BlockRef;

/**
 * Agility leading Excavation, first ability: a slide into dirt, sand, gravel or clay with a shovel in your hotbar digs
 * a one by two hole ahead of you as you go, the drops landing in your inventory and the shovel taking the wear.
 */
public final class SandSwimmer extends PairAbility<SandSwimmer.Config> {
  private static final Id CUE_DIG = Id.adapt("agility/sand_swim");
  private static final Id AIR = Id.minecraft("air");
  private final AgilityMoves.SlideSpotter slides = new AgilityMoves.SlideSpotter(
      this, this::watchesSlide, this::onSlide);

  public SandSwimmer(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("iron_shovel"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().blocksByLevel, level)), 1);
  }

  @Override
  public boolean paysOut() {
    return true;
  }

  @Handle(priority = EventPriority.LOWEST)
  public void before(PlayerToggleSneakEvent e) {
    slides.before(e);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void after(PlayerToggleSneakEvent e) {
    slides.after(e);
  }

  private boolean watchesSlide(PlayerRef player) {
    return getActiveLevel(player) > 0 && shovelSlot(player) >= 0;
  }

  private void onSlide(PlayerRef player) {
    fire(player, null, player.location(), false);
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    Vec3 look = player.location().direction().withY(0D);
    if (look.lengthSquared() <= 1.0E-4D) {
      return Outcome.MISSED;
    }
    new Dig(player, look.normalize(), byLevel(getConfig().blocksByLevel, use.level())).step();
    return Outcome.INSTANT;
  }

  /** Breaks the soft blocks just ahead of a sliding player each tick until the slide or the budget ends. */
  private final class Dig {
    private final PlayerRef player;
    private final Vec3 direction;
    private int left;

    private Dig(PlayerRef player, Vec3 direction, int left) {
      this.player = player;
      this.direction = direction;
      this.left = left;
    }

    private void step() {
      if (left <= 0 || !player.isOnline() || !AgilityMoves.sliding(player)) {
        return;
      }
      BlockRef feet = player.world().blockAt(player.location().add(direction.multiply(getConfig().aheadBlocks)));
      for (BlockRef block : new BlockRef[]{feet, feet.relative(0, 1, 0)}) {
        if (left > 0 && dig(block)) {
          left--;
        }
      }
      AdaptApi.scheduler().runEntity(player, this::step, 1L);
    }

    private boolean dig(BlockRef block) {
      int slot = shovelSlot(player);
      if (slot < 0 || !ExcavationSoftFall.isSoftGround(block.type()) || Mutations.farmed(block)
          || getActiveBlockBreakLevel(player, block.location()) <= 0) {
        return false;
      }
      ItemRef shovel = player.inventory().item(slot);
      Id material = block.type();
      if (!ProtectionProbes.attemptBlockBreakProbe(player, block) || !material.equals(block.type())) {
        return false;
      }
      var drops = block.drops(shovel, player);
      block.setType(AIR, true);
      if (material.equals(block.type())) {
        return false;
      }
      for (ItemRef drop : drops) {
        if (FlyInPort.current().available()) {
          FlyInPort.current().fly(drop, block.center(), player, FlyInSpec.SINGLE);
        }
        for (ItemRef left : player.inventory().addItem(drop)) {
          player.world().dropItem(player.location().position(), left);
        }
      }
      shovel.setDamage(shovel.damage() + 1);
      if (shovel.maxDamage() > 0 && shovel.damage() >= shovel.maxDamage()) {
        player.inventory().clear(slot);
      } else {
        player.inventory().setItem(slot, shovel);
      }
      cue(block.center(), new FxCue(CUE_DIG, AgilityMoves.args(SandSwimmer.this).id("block", material).build()), FxPriority.TRAIL, FxKind.AESTHETIC, player, (FxEmitter fx) -> fx
          .particle(Particles.blockCrack(block.state()), 6, 0D, 0.2D, 0D, 0.3D, 0.05D)
          .sound(Sounds.BLOCK_SAND_BREAK, 0.6F, 1F));
      return true;
    }
  }

  /** The first hotbar slot holding a shovel, or -1. */
  private static int shovelSlot(PlayerRef player) {
    for (int slot = 0; slot < 9; slot++) {
      if (ItemKinds.isShovel(player.inventory().item(slot))) {
        return slot;
      }
    }
    return -1;
  }

  @ConfigDescription("A slide into soft ground with a shovel in the hotbar digs through it.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Blocks one slide digs at levels 1, 2 and 3.", impact = "Higher values tunnel further.")
    int[] blocksByLevel = {4, 5, 6};
    @ConfigDoc(value = "How far ahead of your feet the dig reaches, in blocks.", impact = "Higher values clear the way sooner.")
    double aheadBlocks = 0.8D;

    public Config() {
      cooldownMillisByLevel = new long[]{8_000L, 6_000L, 4_000L};
    }
  }
}
