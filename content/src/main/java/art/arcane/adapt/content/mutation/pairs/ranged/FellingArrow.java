package art.arcane.adapt.content.mutation.pairs.ranged;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.world.BreakWavePort;
import art.arcane.adapt.api.world.BreakWaveSpec;
import art.arcane.adapt.content.adaptation.ranged.ProjectileMemo;
import art.arcane.adapt.content.adaptation.ranged.ShotFilter;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityShootBowEvent;
import art.arcane.adapt.platform.event.entity.ProjectileHitEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.BlockFace;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.world.BlockRef;

import java.util.ArrayList;
import java.util.List;

/**
 * Ranged leading Axes, third ability: a fully drawn arrow into a natural log knocks the top logs off that tree, as Axe
 * Chop fells them, and Fetch Shot brings them to you.
 */
public final class FellingArrow extends PairAbility<FellingArrow.Config> {
  private static final ProjectileMemo<Boolean> FULL = ProjectileMemo.create();

  public FellingArrow(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("oak_log"));
  }

  @Override
  public boolean paysOut() {
    return true;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, byLevel(getConfig().logsByLevel, level), 1);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityShootBowEvent e) {
    PlayerRef player = ArrowShots.archer(e, getConfig().launchers, getConfig().projectiles);
    if (player != null && ArrowShots.fullDraw(e) && getActiveLevel(player) > 0) {
      FULL.set(ArrowShots.arrow(e), true);
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(ProjectileHitEvent e) {
    PlayerRef player = ArrowShots.blockArcher(e, getConfig().projectiles);
    if (player == null || !FULL.has(e.projectile()) || !log(e.hitBlock().type()) || getActiveLevel(player) <= 0) {
      return;
    }
    FULL.remove(e.projectile());
    fire(player, null, e.hitBlock().center(), Mutations.farmed(e.hitBlock()), e);
  }

  @Override
  public Outcome run(BlockUse use) {
    ProjectileHitEvent e = context(ProjectileHitEvent.class);
    if (e == null) {
      return Outcome.MISSED;
    }
    BlockRef top = e.hitBlock();
    Id type = top.type();
    for (int i = 0; i < getConfig().maxTrunk && type.equals(top.relative(BlockFace.UP).type()); i++) {
      top = top.relative(BlockFace.UP);
    }
    List<BlockRef> felled = new ArrayList<>();
    BlockRef at = top;
    for (int i = 0; i < byLevel(getConfig().logsByLevel, use.level()) && type.equals(at.type()); i++) {
      if (Mutations.farmed(at) || !canBlockBreak(use.player(), at.location())) {
        break;
      }
      felled.add(at);
      at = at.relative(BlockFace.DOWN);
    }
    if (felled.isEmpty()) {
      return Outcome.MISSED;
    }
    PlayerRef player = use.player();
    BreakWaveSpec wave = new BreakWaveSpec(1, 2, (BlockRef log) -> log.setType(Id.minecraft("air"), true), null);
    if (!BreakWavePort.current().available() || !BreakWavePort.current().start(player, felled, wave)) {
      for (BlockRef log : felled) {
        log.setType(Id.minecraft("air"), true);
        fx(log.center(), FxPriority.GAMEPLAY, FxKind.AESTHETIC, player).burst(Particles.CRIT, 4, 0.3D);
      }
    }
    ArrowShots.flyHome(AdaptApi.platform().host().items().create(type, felled.size()), felled.getFirst().center(), player);
    for (ItemRef leftover : player.inventory().addItem(AdaptApi.platform().host().items().create(type, felled.size()))) {
      player.world().dropItemNaturally(player.location().position(), leftover);
    }
    return Outcome.INSTANT;
  }

  private static boolean log(Id type) {
    String path = type.path();
    return (path.endsWith("_log") || path.endsWith("_stem")) && !path.startsWith("stripped_");
  }

  @ConfigDescription("A fully drawn arrow into a natural log knocks the top logs off the tree and brings them to you.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = ShotFilter.LAUNCHERS_DOC, impact = ShotFilter.LAUNCHERS_IMPACT)
    List<String> launchers = new ArrayList<>(ShotFilter.BOW);
    @ConfigDoc(value = ShotFilter.PROJECTILES_DOC, impact = ShotFilter.PROJECTILES_IMPACT)
    List<String> projectiles = new ArrayList<>(ShotFilter.ARROWS_AND_TRIDENTS);
    @ConfigDoc(value = "Logs knocked off per arrow at levels 1, 2 and 3.", impact = "Higher values fell more of the tree.")
    int[] logsByLevel = {1, 2, 3};
    @ConfigDoc(value = "Most trunk blocks climbed to find the top.", impact = "Higher values reach the top of taller trees.")
    int maxTrunk = 32;

    public Config() {
      cooldownMillisByLevel = new long[]{6_000L, 5_000L, 4_000L};
    }
  }
}
