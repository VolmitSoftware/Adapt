package art.arcane.adapt.content.mutation.pairs.unarmed;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.content.adaptation.unarmed.UnarmedFx;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.block.BlockDamageEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.BlockRef;

import java.util.ArrayList;
import java.util.List;

/**
 * Unarmed leading Architect, second ability: a Battering Charge into a wall of placed blocks smashes through it and
 * sends the blocks to your inventory.
 */
public final class BreachCharge extends PairAbility<BreachCharge.Config> {
  private static final Id AIR = Id.minecraft("air");

  public BreachCharge(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("tnt"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, byLevel(getConfig().blocksByLevel, level), 1);
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(BlockDamageEvent e) {
    PlayerRef player = e.player();
    if (!e.isCancelled() && UnarmedKit.sprintPunch(player) && getActiveLevel(player) > 0
        && Mutations.farmed(e.block()) && e.block().isSolid()) {
      fire(player, null, e.block().center(), false, e.block());
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    BlockRef punched = context(BlockRef.class);
    PlayerRef player = use.player();
    if (punched == null) {
      return Outcome.MISSED;
    }
    Vec3 look = UnarmedKit.flatLook(player);
    int most = byLevel(getConfig().blocksByLevel, use.level());
    List<BlockRef> wall = new ArrayList<>(most);
    for (int distance = 0; distance <= getConfig().depth && wall.size() < most; distance++) {
      for (int height = 0; height <= 1 && wall.size() < most; height++) {
        BlockRef block = punched.relative((int) Math.round(look.x() * distance), height,
            (int) Math.round(look.z() * distance));
        if (block.isSolid() && Mutations.farmed(block) && canBlockBreak(player, block.location())
            && !wall.contains(block)) {
          wall.add(block);
        }
      }
    }
    if (wall.isEmpty()) {
      return Outcome.MISSED;
    }
    UnarmedFx.shock(punched.center(), 1.5D, 0.5D, player);
    if (!UnarmedFx.breakWave(player, wall, (BlockRef block) -> breach(player, block, true))) {
      for (BlockRef block : wall) {
        breach(player, block, false);
      }
    }
    fx(punched.center(), FxPriority.COMBAT, FxKind.AESTHETIC, player).sound(Sounds.ENTITY_GENERIC_EXPLODE, 0.5F, 1.2F);
    return Outcome.INSTANT;
  }

  private void breach(PlayerRef player, BlockRef block, boolean flies) {
    ItemRef item = AdaptApi.platform().host().items().create(block.state().placementItem(), 1);
    if (!flies || !UnarmedFx.flyIn(item, block.center(), player)) {
      fx(block.center(), FxPriority.COMBAT, FxKind.AESTHETIC, player)
          .particle(Particles.blockCrack(block.state()), 8, 0.3D, 0.3D, 0.3D, 0.1D, 0D);
    }
    block.setType(AIR, true);
    for (ItemRef rest : player.inventory().addItem(item)) {
      player.world().dropItem(player.location().position(), rest);
    }
  }

  @ConfigDescription("A Battering Charge into placed blocks smashes through and sends them to your inventory.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Blocks one charge breaks at levels 1, 2 and 3.", impact = "Higher values break bigger holes.")
    int[] blocksByLevel = {3, 4, 5};
    @ConfigDoc(value = "How many blocks deep past the punched one the charge reaches.", impact = "Higher values break thicker walls.")
    int depth = 2;

    public Config() {
      cooldownMillisByLevel = new long[]{4_000L, 4_000L, 4_000L};
    }
  }
}
