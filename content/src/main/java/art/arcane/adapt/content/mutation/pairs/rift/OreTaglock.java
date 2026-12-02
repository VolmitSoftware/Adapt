package art.arcane.adapt.content.mutation.pairs.rift;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.content.ReceiveCancelledEvents;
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
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.projectile.ThrownHit;
import art.arcane.adapt.api.projectile.ThrownPort;
import art.arcane.adapt.api.projectile.ThrownSpec;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.text.Text;
import art.arcane.adapt.api.world.BreakWavePort;
import art.arcane.adapt.api.world.BreakWaveSpec;
import art.arcane.adapt.content.adaptation.pickaxe.PickaxeAutosmelt;
import art.arcane.adapt.content.adaptation.pickaxe.PickaxeVein;
import art.arcane.adapt.content.adaptation.rift.RiftCues;
import art.arcane.adapt.content.adaptation.rift.RiftEnderTaglock;
import art.arcane.adapt.content.adaptation.rift.RiftFidelity;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.UseResult;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.BlockRef;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/**
 * Rift leading Pickaxe, second ability: sneak-hit an ore with a plain ender pearl to tag it, and throwing that pearl
 * mines the ore with your pickaxe from afar, its drops landing in your inventory.
 */
public final class OreTaglock extends PairAbility<OreTaglock.Config> {
  private static final Rgb ORE_TINT = new Rgb(120, 220, 200);
  private static final Id CUE = Id.adapt("rift/ore_taglock");

  private static final String KIND = "ore";
  private static final Id AIR = Id.minecraft("air");
  private static final Id SILK_TOUCH = Id.minecraft("silk_touch");
  private static final int HOTBAR = 9;

  public OreTaglock(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("raw_iron"));
  }

  @Override
  public boolean paysOut() {
    return true;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().rangeByLevel, level), 0), 1);
  }

  @Handle(priority = EventPriority.HIGH)
  public void tag(PlayerInteractEvent e) {
    PlayerRef player = e.player();
    BlockRef ore = e.clickedBlock();
    if (e.action() != InteractAction.LEFT_CLICK_BLOCK || ore == null || !player.isSneaking()
        || !RiftTaglockMarks.isTaggable(player.inventory().mainHand(), KIND) || !PickaxeVein.isOre(ore.type())
        || getActiveLevel(player) <= 0) {
      return;
    }
    e.setCancelled(true);
    RiftTaglockMarks.tag(player, KIND, RiftTaglockMarks.block(ore),
        Text.key(getLocalizationKey() + ".name").resolve(), RiftTaglockMarks.displayName(ore.type()));
    RiftFidelity.outlineBlock(player, "ore-tag", ore.location(), ORE_TINT, 6000);
    cue(ore.center(), FxCue.of(RiftCues.TAGLOCK_MARK), FxPriority.TRANSITION, FxKind.AESTHETIC, player,
        (FxEmitter cueFx) -> cueFx
        .particle(Particles.REVERSE_PORTAL, 10, 0, 0, 0, 0.35D, 0.03D)
        .sound(Sounds.BLOCK_RESPAWN_ANCHOR_CHARGE, 0.5F, 1.5F));
  }

  @ReceiveCancelledEvents
  @Handle(priority = EventPriority.LOWEST)
  public void toss(PlayerInteractEvent e) {
    ItemRef pearl = RiftTaglockMarks.thrown(e);
    String target = RiftTaglockMarks.target(pearl, KIND);
    if (target == null || e.useItem() == UseResult.DENY) {
      return;
    }
    e.setCancelled(true);
    PlayerRef player = e.player();
    BlockRef ore = RiftTaglockMarks.block(player, target);
    if (ore != null && !PickaxeVein.isOre(ore.type())) {
      RiftTaglockMarks.clear(player, e.hand(), pearl);
      RiftFidelity.clearMark(player, "ore-tag");
      return;
    }
    if (ore == null || getActiveLevel(player) <= 0) {
      return;
    }
    fire(player, null, ore.center(), Mutations.farmed(ore), new Toss(e.hand(), pearl, ore));
  }

  @Override
  public Outcome run(BlockUse use) {
    Toss toss = context(Toss.class);
    PlayerRef player = use.player();
    if (toss == null || !PickaxeVein.isOre(toss.ore().type())) {
      return Outcome.MISSED;
    }
    BlockRef ore = toss.ore();
    double range = byLevel(getConfig().rangeByLevel, use.level());
    ItemRef pick = pickaxe(player);
    if (pick == null || !ore.isPreferredTool(pick) || player.location().distanceSquared(ore.center()) > range * range
        || !canBlockBreak(player, ore.location())) {
      return Outcome.MISSED;
    }
    Id type = ore.type();
    if (ThrownPort.current().available() && BreakWavePort.current().available()) {
      RiftTaglockMarks.spend(player, toss.hand(), toss.pearl());
      RiftFidelity.clearMark(player, "ore-tag");
      throwAt(player, ore, type, pick);
      return Outcome.INSTANT;
    }
    List<ItemRef> drops = smelted(player, type, pick, ore.drops(pick, player));
    ore.setType(AIR, true);
    RiftTaglockMarks.spend(player, toss.hand(), toss.pearl());
    for (ItemRef drop : drops) {
      RiftTaglockMarks.give(player, drop);
    }
    Loc chest = player.location().add(0D, 1.1D, 0D);
    cue(ore.center(), new FxCue(CUE, RiftCues.path(ore.center(), chest)), FxPriority.TRANSITION, FxKind.AESTHETIC,
        player, (FxEmitter cueFx) -> {
          cueFx.particle(Particles.REVERSE_PORTAL, 14, 0, 0, 0, 0.35D, 0.05D).sound(Sounds.BLOCK_STONE_BREAK, 0.8F, 0.8F);
          RiftCues.threadRig(this, ore.center(), chest, player);
        });
    fx(player, FxPriority.TRANSITION, FxKind.AESTHETIC, player).sound(Sounds.ENTITY_ENDERMAN_TELEPORT, 0.5F, 1.6F);
    return Outcome.INSTANT;
  }

  /**
   * A real taglock flies straight to the ore with a tether behind it; on impact the ore cracks through its stages and
   * breaks, and the drops fly back along the tether into the inventory.
   */
  private void throwAt(PlayerRef player, BlockRef ore, Id type, ItemRef pick) {
    Loc from = player.eyeLocation();
    Vec3 toward = ore.center().position().subtract(from.position());
    Vec3 velocity = toward.lengthSquared() < 1.0E-6D ? from.direction() : toward.normalize().multiply(1.4D);
    int flight = (int) Math.min(60D, Math.ceil(toward.length() / 1.4D) + 4D);
    RiftFidelity.tether(player, "ore-pull", RiftFidelity.hand(player), ore.center(), flight + 20);
    ThrownSpec spec = ThrownSpec.builder(RiftEnderTaglock.TAGLOCK_STYLE)
        .spin(14D)
        .gravity(0D)
        .drag(0D)
        .lifetimeTicks(flight + 10)
        .onHit((ThrownHit hit) -> {
          hit.thrown().remove();
          crack(player, ore, type, pick);
        })
        .build();
    if (ThrownPort.current().throwItem(player, RiftEnderTaglock.taglockBase(), from, velocity, spec).isEmpty()) {
      crack(player, ore, type, pick);
    }
  }

  private void crack(PlayerRef player, BlockRef ore, Id type, ItemRef pick) {
    AdaptApi.scheduler().runAt(ore.location(), () -> BreakWavePort.current().start(player, List.of(ore),
        new BreakWaveSpec(1, 8, (BlockRef block) -> {
          if (!block.type().equals(type)) {
            return;
          }
          List<ItemRef> drops = smelted(player, type, pick, block.drops(pick, player));
          Loc at = block.center();
          block.setType(AIR, true);
          AdaptApi.scheduler().runEntity(player, () -> {
            for (ItemRef drop : drops) {
              RiftTaglockMarks.give(player, drop);
              RiftFidelity.toPlayer(this, player, drop.copyWithAmount(1), at);
            }
          });
        }, null)));
  }

  /** The pickaxe in the off hand, else the first one on the hotbar. */
  private static @Nullable ItemRef pickaxe(PlayerRef player) {
    ItemRef off = player.inventory().offHand();
    if (ItemKinds.isPickaxe(off)) {
      return off;
    }
    for (int slot = 0; slot < HOTBAR; slot++) {
      ItemRef item = player.inventory().item(slot);
      if (ItemKinds.isPickaxe(item)) {
        return item;
      }
    }
    return null;
  }

  /** The drops with raw ores turned into ingots when Autosmelt works for the player and the pick has no Silk Touch. */
  private static List<ItemRef> smelted(PlayerRef player, Id ore, ItemRef pick, List<ItemRef> drops) {
    PickaxeAutosmelt autosmelt = owned(PickaxeAutosmelt.ID, PickaxeAutosmelt.class);
    Id ingot = PickaxeAutosmelt.getIngotFor(ore);
    if (autosmelt == null || !autosmelt.isEnabled() || ingot == null || pick.enchantments().containsKey(SILK_TOUCH)
        || Mutations.level(autosmelt, (Adaptation<?> a) -> a.getActiveLevel(player)) <= 0) {
      return drops;
    }
    List<ItemRef> out = new ArrayList<>(drops.size());
    for (ItemRef drop : drops) {
      out.add(PickaxeAutosmelt.isNativeRawDrop(ore, drop.type())
          ? AdaptApi.platform().host().items().create(ingot, drop.amount()) : drop);
    }
    return out;
  }

  private record Toss(Hand hand, ItemRef pearl, BlockRef ore) {
  }

  @ConfigDescription("Tag an ore with an ender pearl, then throw the pearl to mine it from afar into your inventory.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Farthest a tagged ore can be when you throw the pearl, at levels 1, 2 and 3, in blocks.", impact = "Higher values mine ores from farther away.")
    double[] rangeByLevel = {16D, 24D, 32D};

    public Config() {
      cooldownMillisByLevel = new long[]{30_000L, 20_000L, 10_000L};
    }
  }
}
