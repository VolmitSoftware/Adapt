package art.arcane.adapt.content.mutation.pairs.kinetics;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.world.FlyInPort;
import art.arcane.adapt.api.world.FlyInSpec;
import art.arcane.adapt.api.attribute.AdaptAttributeService;
import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.herbalism.HerbalismSeedSower;
import art.arcane.adapt.content.adaptation.kinetics.KineticsTerminalToggle;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.AttributeMod;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.PlayerMoveEvent;
import art.arcane.adapt.platform.value.BlockFace;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.world.BlockRef;

import java.util.Map;
import java.util.UUID;

/** Kinetics leading Herbalism, second ability: seeds fall and plant the farmland below you while you hang. */
public final class AerialSowing extends PairAbility<AerialSowing.Config> {
  private static final Id CUE_SEED_LAND = Id.adapt("kinetics/seed_land");
  private static final int MAX_DROP = 12;
  private static final int SECOND = 20;
  private final Map<UUID, Integer> lastSow = playerState();

  public AerialSowing(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("melon_seeds"));
  }

  @Override
  public boolean paysOut() {
    return true;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().seedsPerSecondByLevel, level), 0), 1);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerMoveEvent e) {
    PlayerRef p = e.player();
    int level = getActiveLevel(p);
    if (level <= 0 || p.isOnGround() || !hanging(p)) {
      return;
    }
    int every = Math.max(1, SECOND / byLevel(getConfig().seedsPerSecondByLevel, level));
    Integer last = lastSow.get(p.uuid());
    if (last != null && p.ticksLived() - last < every && p.ticksLived() >= last) {
      return;
    }
    BlockRef farmland = farmlandBelow(p);
    if (farmland != null && HerbalismSowing.seed(p) != null) {
      lastSow.put(p.uuid(), p.ticksLived());
      fire(p, null, farmland.center(), false, farmland);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    BlockRef farmland = context(BlockRef.class);
    PlayerRef p = use.player();
    if (farmland == null || !canBlockPlace(p, farmland.relative(BlockFace.UP).location())) {
      return Outcome.MISSED;
    }
    Id seed = HerbalismSowing.seed(p);
    if (seed != null && FlyInPort.current().available()) {
      Loc from = p.location().add(0D, 0.2D, 0D);
      Loc to = farmland.center().add(0D, 0.6D, 0D);
      int ticks = Math.max(4, (int) Math.round(Math.sqrt(Math.max(0D, from.y() - to.y()) / 0.04D)));
      if (FlyInPort.current().fly(AdaptApi.platform().host().items().create(seed, 1), from, to,
          new FlyInSpec(1, ticks, 0.05D, null))) {
        AdaptApi.scheduler().runAt(to, () -> {
          if (HerbalismSowing.sow(p, farmland)) {
            sprout(p, farmland);
          }
        }, ticks);
        return Outcome.INSTANT;
      }
    }
    if (!HerbalismSowing.sow(p, farmland)) {
      return Outcome.MISSED;
    }
    sprout(p, farmland);
    return Outcome.INSTANT;
  }

  private void sprout(PlayerRef p, BlockRef farmland) {
    cue(farmland.center().add(0D, 1D, 0D), KineticsKit.cue(CUE_SEED_LAND, this), FxPriority.TRAIL, FxKind.AESTHETIC, p, (FxEmitter fx) -> fx
        .particle(Particles.HAPPY_VILLAGER, 3, 0, 0.1D, 0, 0.2D, 0D));
  }

  private static boolean hanging(PlayerRef p) {
    Id key = AdaptAttributeService.get().modifierKey(KineticsTerminalToggle.ID.toString(), "terminal-gravity");
    AttributeMod gravity = p.hasAttribute(Attributes.GRAVITY) ? p.modifier(Attributes.GRAVITY, key) : null;
    return gravity != null && gravity.amount() < 0D;
  }

  private static BlockRef farmlandBelow(PlayerRef p) {
    BlockRef feet = p.world().blockAt(p.location());
    for (int depth = 1; depth <= MAX_DROP; depth++) {
      BlockRef block = feet.relative(BlockFace.DOWN, depth);
      if (!block.isAir()) {
        return block.relative(BlockFace.UP).isAir() && HerbalismSeedSower.FARMLAND.equals(block.type()) ? block : null;
      }
    }
    return null;
  }

  @ConfigDescription("While you hang with Terminal Toggle over farmland, seeds from your inventory fall and plant beneath you.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Seeds planted each second at levels 1, 2 and 3.", impact = "Higher values sow a field faster.")
    int[] seedsPerSecondByLevel = {1, 2, 3};
  }
}
