package art.arcane.adapt.content.mutation.pairs.nether;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.axe.AxeFidelity;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.NetherDeclarations;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityExplodeEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.world.BlockRef;
import org.jetbrains.annotations.Nullable;

import java.util.Iterator;
import java.util.List;

/**
 * Nether leading Excavation, third ability: when a ghast fireball bursts near you, the blocks it knocks loose close to
 * the blast come to you as drops instead of being lost.
 */
public final class CraterSalvage extends PairAbility<CraterSalvage.Config> {
  public CraterSalvage(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("tnt"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().radiusByLevel, level), 0), 1);
  }

  @Override
  public boolean paysOut() {
    return true;
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(EntityExplodeEvent e) {
    if (e.isCancelled() || e.blocks().isEmpty() || !NetherKit.ghastFireball(e.entity())) {
      return;
    }
    PlayerRef player = salvager(e.location());
    if (player != null) {
      fire(player, null, e.location(), false, e);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    EntityExplodeEvent e = context(EntityExplodeEvent.class);
    if (e == null) {
      return Outcome.MISSED;
    }
    PlayerRef player = use.player();
    double radius = byLevel(getConfig().radiusByLevel, use.level());
    Loc center = e.location();
    ItemRef hand = NetherKit.item(Id.minecraft("diamond_pickaxe"), 1);
    int salvaged = 0;
    Iterator<BlockRef> blocks = e.blocks().iterator();
    while (blocks.hasNext()) {
      BlockRef block = blocks.next();
      if (block.center().distanceSquared(center) > (radius + 0.5D) * (radius + 0.5D) || Mutations.farmed(block)
          || !canBlockBreak(player, block.location())) {
        continue;
      }
      List<ItemRef> drops = block.drops(hand, player);
      AxeFidelity.flyIn(drops, block.center(), player);
      for (ItemRef drop : drops) {
        NetherKit.give(player, drop);
      }
      block.setType(Id.minecraft("air"), true);
      blocks.remove();
      salvaged++;
    }
    if (salvaged <= 0) {
      return Outcome.MISSED;
    }
    AxeFidelity.cue(this, center, NetherDeclarations.Cues.CRATER_LIFT, FxArgs.EMPTY, FxPriority.TRANSITION,
        FxKind.AESTHETIC,
        player, () -> fx(player.location().add(0D, 1D, 0D), FxPriority.TRANSITION, FxKind.AESTHETIC, player)
            .burst(Particles.ASH, 8, 0.5D));
    return Outcome.INSTANT;
  }

  private @Nullable PlayerRef salvager(Loc at) {
    double reach = getConfig().reach;
    PlayerRef best = null;
    double bestDistance = Double.MAX_VALUE;
    for (EntityRef nearby : at.world().nearbyEntities(at.position(), reach, reach, reach)) {
      if (nearby instanceof PlayerRef player && getActiveLevel(player) > 0) {
        double distance = player.location().distanceSquared(at);
        if (distance < bestDistance) {
          best = player;
          bestDistance = distance;
        }
      }
    }
    return best;
  }

  @ConfigDescription("Blocks a ghast fireball knocks loose near you drop into your inventory.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Radius around the blast whose blocks you salvage, at levels 1, 2 and 3.", impact = "Higher values salvage more of the crater.")
    double[] radiusByLevel = {1D, 2D, 3D};
    @ConfigDoc(value = "How near the blast you must be to salvage it, in blocks.", impact = "Higher values salvage blasts further away.")
    double reach = 8D;

    public Config() {
      cooldownMillisByLevel = new long[]{20_000L, 20_000L, 20_000L};
    }
  }
}
