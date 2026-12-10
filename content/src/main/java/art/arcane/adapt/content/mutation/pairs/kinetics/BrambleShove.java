package art.arcane.adapt.content.mutation.pairs.kinetics;

import art.arcane.adapt.api.world.TemporaryBlocks;
import art.arcane.adapt.api.field.AnchorPort;
import art.arcane.adapt.api.field.AnchorSpec;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.kinetics.KineticsDeadZone;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.value.BlockFace;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.world.BlockRef;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/** Kinetics leading Herbalism, third ability: Dead Zone shoves a creature into sweet berry bushes that sprout at its feet. */
public final class BrambleShove extends PairAbility<BrambleShove.Config> {
  private static final Id CUE_GROW = Id.adapt("kinetics/bramble_grow");
  private static final Id CUE_WITHER = Id.adapt("kinetics/bramble_wither");
  private static final Id BUSH = Id.minecraft("sweet_berry_bush");
  private static final Id AIR = Id.minecraft("air");
  private static final Set<String> SOIL = Set.of("grass_block", "dirt", "coarse_dirt", "rooted_dirt", "podzol",
      "farmland", "moss_block", "mud", "muddy_mangrove_roots", "mycelium");
  private static final int[][] SPOTS = {{0, 0}, {1, 0}, {-1, 0}, {0, 1}, {0, -1}};

  public BrambleShove(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("sweet_berries"));
    requires(KineticsDeadZone.ID);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().bushesByLevel, level), 0), 1);
    statLore(v, Format.duration(byLevel(getConfig().lastTicksByLevel, level) * 50D, 0), 2);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDamageByEntityEvent e) {
    if (e.isCancelled() || !(e.entity() instanceof PlayerRef p) || !(e.damager() instanceof LivingRef attacker)
        || attacker.uuid().equals(p.uuid()) || getActiveLevel(p) <= 0 || !ItemKinds.isSpear(p.inventory().mainHand())) {
      return;
    }
    KineticsDeadZone zone = PairAbility.owned(KineticsDeadZone.ID, KineticsDeadZone.class);
    int zoneLevel = KineticsKit.learned(KineticsDeadZone.ID, p);
    if (zone != null && zoneLevel > 0 && p.location().distance(attacker.location()) <= zone.getDeadZoneRange(zoneLevel)) {
      fire(p, attacker, attacker.location(), false);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    LivingRef target = use.target();
    if (target == null || !canDamageTarget(use.player(), target)) {
      return Outcome.MISSED;
    }
    PlayerRef p = use.player();
    int bushes = byLevel(getConfig().bushesByLevel, use.level());
    long last = byLevel(getConfig().lastTicksByLevel, use.level());
    AdaptApi.scheduler().runEntity(target, () -> sprout(p, target, bushes, last), getConfig().landingTicks);
    return Outcome.INSTANT;
  }

  private void sprout(PlayerRef p, LivingRef target, int bushes, long last) {
    if (!target.isValid() || target.isDead()) {
      return;
    }
    BlockRef feet = target.world().blockAt(target.location());
    List<BlockRef> placed = new ArrayList<>();
    for (int[] spot : SPOTS) {
      if (placed.size() >= bushes) {
        break;
      }
      BlockRef block = feet.relative(spot[0], 0, spot[1]);
      BlockRef below = block.relative(BlockFace.DOWN);
      if (block.isAir() && below.type().isMinecraft() && SOIL.contains(below.type().path())
          && canBlockPlace(p, block.location())) {
        block.setType(BUSH, false);
        TemporaryBlocks.hold(block);
        placed.add(block);
      }
    }
    if (placed.isEmpty()) {
      return;
    }
    if (AnchorPort.current().available()) {
      for (BlockRef block : placed) {
        AnchorPort.current().place(block.center(), new AnchorSpec(getId(), block.x() + ":" + block.y() + ":" + block.z(),
            KineticsKit.cue(CUE_GROW, this), (int) last, false));
      }
    } else {
      cue(feet.center(), KineticsKit.cue(CUE_GROW, this), FxPriority.COMBAT, FxKind.AESTHETIC, p, (FxEmitter fx) -> fx.particle(Particles.HAPPY_VILLAGER, 6, 0, 0.3D, 0, 0.5D, 0D));
    }
    AdaptApi.scheduler().runAt(feet.location(), () -> {
      for (BlockRef block : placed) {
        TemporaryBlocks.release(block);
        if (BUSH.equals(block.type())) {
          block.setType(AIR, false);
          cue(block.center(), KineticsKit.cue(CUE_WITHER, this), FxPriority.TRAIL, FxKind.AESTHETIC, p, (FxEmitter fx) -> { });
        }
      }
    }, last);
  }

  @ConfigDescription("Dead Zone shoves a creature into sweet berry bushes that sprout at its feet, slowing and pricking it.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Bushes that sprout at levels 1, 2 and 3.", impact = "Higher values trap the creature in more brambles.")
    int[] bushesByLevel = {1, 2, 3};
    @ConfigDoc(value = "Time the bushes last at levels 1, 2 and 3, in ticks.", impact = "Higher values keep the brambles longer.")
    int[] lastTicksByLevel = {60, 100, 160};
    @ConfigDoc(value = "Ticks after the shove that the bushes sprout, where the creature lands.", impact = "Higher values wait longer for the landing.")
    int landingTicks = 10;

    public Config() {
      cooldownMillisByLevel = new long[]{3_000L, 3_000L, 3_000L};
    }
  }
}
