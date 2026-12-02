package art.arcane.adapt.content.mutation.pairs.ranged;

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
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.content.adaptation.ranged.RangedFidelity;
import art.arcane.adapt.content.adaptation.ranged.ShotFilter;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.GameMode;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.ProjectileHitEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.BlockFace;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.platform.world.BlockStateRef;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Ranged leading Architect, third ability: an arrow shot into a wall with ladders or scaffolding in the off hand lays
 * a line of them from where it struck down to the ground.
 */
public final class LadderArrow extends PairAbility<LadderArrow.Config> {
  private static final Id LADDER = Id.minecraft("ladder");
  private static final Id SCAFFOLDING = Id.minecraft("scaffolding");

  public LadderArrow(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("ladder"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, byLevel(getConfig().rungsByLevel, level), 1);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(ProjectileHitEvent e) {
    PlayerRef player = ArrowShots.blockArcher(e, getConfig().projectiles);
    if (player == null || e.hitFace() == null || !e.hitFace().isHorizontal() || getActiveLevel(player) <= 0) {
      return;
    }
    ItemRef off = player.inventory().offHand();
    if (!ArrowShots.holds(off, LADDER) && !ArrowShots.holds(off, SCAFFOLDING)) {
      return;
    }
    fire(player, null, e.hitBlock().center(), false, e);
  }

  @Override
  public Outcome run(BlockUse use) {
    ProjectileHitEvent e = context(ProjectileHitEvent.class);
    PlayerRef player = use.player();
    ItemRef off = player.inventory().offHand();
    if (e == null || off == null || off.isEmpty()) {
      return Outcome.MISSED;
    }
    boolean ladder = LADDER.equals(off.type());
    BlockFace face = e.hitFace();
    boolean free = player.gameMode() == GameMode.CREATIVE;
    int rungs = Math.min(byLevel(getConfig().rungsByLevel, use.level()), free ? Integer.MAX_VALUE : off.amount());
    List<BlockRef> column = new ArrayList<>();
    BlockRef at = e.hitBlock().relative(face);
    for (int i = 0; i < rungs && at.isAir(); i++) {
      if ((ladder && !at.relative(face.opposite()).isSolid()) || !canBlockPlace(player, at.location())) {
        break;
      }
      column.add(at);
      if (!at.relative(BlockFace.DOWN).isAir()) {
        break;
      }
      at = at.relative(BlockFace.DOWN);
    }
    if (column.isEmpty()) {
      return Outcome.MISSED;
    }
    BlockStateRef state = AdaptApi.platform().host().items().blockState(off.type());
    if (state == null) {
      return Outcome.MISSED;
    }
    if (ladder) {
      state = state.with("facing", face.name().toLowerCase(Locale.ROOT));
    }
    for (int i = column.size() - 1; i >= 0; i--) {
      column.get(i).setState(state, true);
    }
    if (!free) {
      off.setAmount(off.amount() - column.size());
      player.inventory().setOffHand(off.amount() <= 0 ? AdaptApi.platform().host().items().empty() : off);
    }
    cue(column.get(0).center(), new FxCue(RangedFidelity.CUE_LADDER_ARROW, FxArgs.builder()
        .integer("rungs", column.size()).flag("scaffold", !ladder).build()), FxPriority.GAMEPLAY, FxKind.AESTHETIC, player,
        (FxEmitter emitter) -> emitter.column(Particles.CRIT, 6, column.size()));
    return Outcome.INSTANT;
  }

  @ConfigDescription("An arrow shot into a wall with ladders or scaffolding in the off hand lays a line of them down to the ground.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = ShotFilter.PROJECTILES_DOC, impact = ShotFilter.PROJECTILES_IMPACT)
    List<String> projectiles = new ArrayList<>(ShotFilter.ARROWS_AND_TRIDENTS);
    @ConfigDoc(value = "Most ladders or scaffolds one arrow lays at levels 1, 2 and 3.", impact = "Higher values climb taller walls.")
    int[] rungsByLevel = {6, 10, 14};
  }
}
