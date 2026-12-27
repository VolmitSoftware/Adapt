package art.arcane.adapt.content.mutation.pairs.taming;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.DisplayRig;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.world.FlyInRig;
import art.arcane.adapt.api.world.FlyInSpec;
import art.arcane.adapt.content.adaptation.blocking.GuardFx;
import art.arcane.adapt.content.adaptation.rift.RiftVoidMagnet;
import art.arcane.adapt.content.adaptation.taming.PetFx;
import art.arcane.adapt.content.adaptation.taming.TamingFetch;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.TamingDeclarations;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.ItemEntityRef;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;

import java.util.Map;
import java.util.UUID;

/** Taming leading Rift, second ability: what your wolves fetch goes straight into your ender chest. */
public final class VoidFetch extends WolfErrandAbility<VoidFetch.Config> {
  private static final double FOLD_HEIGHT = 0.1D;
  private static final int CLOSE_TICKS = 8;
  private static final FlyInSpec SWALLOW = new FlyInSpec(1, CLOSE_TICKS, 0.15D, null).endingAt(FlyInSpec.FlightEnd.POINT);
  private final Map<UUID, Window> sentThisMinute = playerState();

  public VoidFetch(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("purpur_block"));
    requires(TamingFetch.ID, RiftVoidMagnet.ID);
    setInterval(2000);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, byLevel(getConfig().itemsPerMinuteByLevel, level), 1);
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    if (PetEvents.level(TamingFetch.ID, player) <= 0 || PetEvents.level(RiftVoidMagnet.ID, player) <= 0) {
      return Outcome.MISSED;
    }
    long now = System.currentTimeMillis();
    Window window = sentThisMinute.get(player.uuid());
    if (window == null || now - window.start >= 60_000L) {
      window = new Window(now);
      sentThisMinute.put(player.uuid(), window);
    }
    int allowance = byLevel(getConfig().itemsPerMinuteByLevel, use.level());
    double reach = getConfig().range;
    int sent = 0;
    for (EntityRef entity : player.nearbyEntities(reach, reach, reach)) {
      if (errands.running(player.uuid()) >= getConfig().maxTrips || window.items >= allowance) {
        break;
      }
      if (!(entity instanceof ItemEntityRef item) || errands.claimed(item.uuid()) || !item.canPlayerPickup()
          || (item.owner() != null && !player.uuid().equals(item.owner())) || item.item().amount() > allowance - window.items) {
        continue;
      }
      MobRef wolf = availableWolf(player, getConfig().wolfRadius, item.location(), (MobRef candidate) -> true);
      if (wolf != null && errands.send(player, wolf, item.location(), item.uuid(), getConfig().walkSpeed, getConfig().tripMillis,
          WolfErrands.item(item, this::intoEnderChest))) {
        window.items += item.item().amount();
        sent++;
      }
    }
    return sent > 0 ? Outcome.INSTANT : Outcome.MISSED;
  }

  private void intoEnderChest(PlayerRef owner, MobRef wolf, ItemRef carried) {
    swallow(owner, wolf, carried.copyWithAmount(1));
    for (ItemRef left : owner.enderChest().addItem(carried)) {
      WolfErrands.drop(wolf.location(), owner.uuid(), left);
    }
  }

  /** The mouthful drops into a fold at the wolf's feet; the puff is around its body, where the owner can see it. */
  private void swallow(PlayerRef owner, MobRef wolf, ItemRef shown) {
    Loc muzzle = PetFx.muzzle(wolf);
    Loc fold = muzzle.withY(wolf.location().y() + FOLD_HEIGHT);
    GuardFx.cue(this, wolf, TamingDeclarations.CUE_RIFT_TEAR, FxArgs.builder().flag("swallow", true).build(),
        FxPriority.COMBAT, owner, (FxEmitter emitter) -> {
          emitter.particle(Particles.REVERSE_PORTAL, 24, 0D, wolf.height() * 0.5D, 0D, 0.4D, 0.05D)
              .sound(Sounds.BLOCK_ENDER_CHEST_OPEN, 0.5F, 1.4F);
          timeline(fold, FxKind.AESTHETIC, owner).duration(CLOSE_TICKS + 1).priority(FxPriority.COMBAT)
              .frame((FxEmitter fx, int tick, double progress) -> {
                if (tick == CLOSE_TICKS) {
                  fx.sound(Sounds.BLOCK_ENDER_CHEST_CLOSE, 0.5F, 1.4F);
                }
              })
              .start();
        });
    FlyInRig.fly(this, shown, muzzle, fold, SWALLOW, owner, DisplayRig::fallbackViewer);
  }

  private static final class Window {
    private final long start;
    private int items;

    private Window(long start) {
      this.start = start;
    }
  }

  @ConfigDescription("Wolves carry nearby drops into your ender chest. Stand a wolf up empty-handed to send it out immediately.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Most items sent to your ender chest each minute at levels 1, 2 and 3.", impact = "Higher values store more.")
    int[] itemsPerMinuteByLevel = {8, 16, 32};
    @ConfigDoc(value = "Range around you in which drops are fetched, in blocks, as Fetch's own range.", impact = "Higher values fetch from farther.")
    double range = 9D;
    @ConfigDoc(value = "Radius around you searched for idle wolves, in blocks.", impact = "Higher values use farther wolves.")
    double wolfRadius = 24D;
    @ConfigDoc(value = "Walking speed of a fetching wolf.", impact = "Higher values bring things back faster.")
    double walkSpeed = 1.3D;
    @ConfigDoc(value = "Longest one trip may take before it is given up, in milliseconds.", impact = "Higher values let wolves go farther.")
    long tripMillis = 15_000L;
    @ConfigDoc(value = "Most trips running for one player at a time.", impact = "Higher values send more wolves at once.")
    int maxTrips = 3;
  }
}
