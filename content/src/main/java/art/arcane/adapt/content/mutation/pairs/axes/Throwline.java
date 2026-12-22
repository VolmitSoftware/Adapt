package art.arcane.adapt.content.mutation.pairs.axes;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.hud.HudStatus;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.preference.CommonPreferences;
import art.arcane.adapt.api.preference.PlayerPreference;
import art.arcane.adapt.api.text.Text;
import art.arcane.adapt.content.adaptation.architect.ArchitectBuilds;
import art.arcane.adapt.content.adaptation.architect.ArchitectPlacement;
import art.arcane.adapt.content.adaptation.axe.upgraded.Worldsplitter;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.AxesDeclarations;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.ProjectileHitEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.world.BlockRef;

import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Axes leading Architect, third ability: a plain axe throw that sticks in a block, with a block in the off hand, lays a
 * straight one-block line of it from the block under the thrower (or their eyes, when they look well up) to where the
 * axe stuck. Each block is paid one for one and recorded as the thrower's placement; occupied spaces stay open.
 */
public final class Throwline extends PairAbility<Throwline.Config> {
  private static final String LANG = "mutated.signature.axes.architect.third.";
  /** Lay a line on plain throws with a block in the off hand. */
  public static final PlayerPreference<CommonPreferences.Toggle> THROWLINE = CommonPreferences.toggle("throwline",
      Text.key(LANG + "throwline"), CommonPreferences.Toggle.ON);
  private static final Id MODDED_HIT = Id.adapt("axes/pair/throwline");

  public Throwline(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("chain"));
    requires(Worldsplitter.ID);
    AxesKit.onImpact(MODDED_HIT, this::impact);
  }

  @Override
  public List<PlayerPreference<?>> getPlayerPreferences() {
    return List.of(CommonPreferences.ENABLED, THROWLINE);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, byLevel(getConfig().rangeByLevel, level), 1);
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(ProjectileHitEvent e) {
    AxesKit.Impact impact = AxesKit.impact(e);
    if (impact != null) {
      impact(impact);
    }
  }

  private void impact(AxesKit.Impact impact) {
    PlayerRef player = impact.thrower();
    BlockRef hit = impact.hitBlock();
    if (hit == null || impact.hitEntity() != null || getActiveLevel(player) <= 0 || AxesKit.thrownSneaking(player, impact.axe())
        || ArchitectBuilds.placedState(player.inventory().offHand()) == null || !lineOn(player)
        || !player.world().uid().equals(hit.world().uid())) {
      return;
    }
    fire(player, null, hit.location(), false, impact);
  }

  /** The preference is saved on the mutation ability that holds this slot, not on the signature. */
  private boolean lineOn(PlayerRef player) {
    MutationSlot slot = getSlot();
    Adaptation<?> ability = AdaptApi.content().adaptation(slot.pair().child(slot.adaptationKey())).orElse(null);
    return (ability == null ? THROWLINE.defaultValue() : ability.preference(player, THROWLINE)) == CommonPreferences.Toggle.ON;
  }

  @Override
  public Outcome run(BlockUse use) {
    AxesKit.Impact impact = context(AxesKit.Impact.class);
    PlayerRef player = use.player();
    ArchitectPlacement placement = ArchitectBuilds.find(ArchitectPlacement.ID, ArchitectPlacement.class);
    ItemRef hand = player.inventory().offHand();
    if (impact == null || impact.hitBlock() == null || placement == null || ArchitectBuilds.placedState(hand) == null) {
      return Outcome.MISSED;
    }
    BlockRef start = start(player);
    BlockRef end = impact.hitBlock();
    int range = byLevel(getConfig().rangeByLevel, use.level());
    if (start.center().distanceSquared(end.center()) > (double) range * range) {
      return Outcome.MISSED;
    }
    List<BlockRef> cells = AxesArchitectBuild.line(start, end);
    ItemRef unit = hand.copyWithAmount(1);
    int perTick = Math.max(1, (int) Math.ceil(cells.size() / (double) Math.max(1, getConfig().layTicks)));
    AtomicBoolean stopped = new AtomicBoolean();
    for (int from = 0, tick = 0; from < cells.size(); from += perTick, tick++) {
      List<BlockRef> part = cells.subList(from, Math.min(cells.size(), from + perTick));
      Runnable lay = () -> lay(player, placement, part, unit, stopped);
      if (tick == 0) {
        lay.run();
      } else if (!AdaptApi.scheduler().runEntity(player, lay, tick)) {
        break;
      }
    }
    Loc at = start.center();
    cue(at, new FxCue(AxesDeclarations.CUE_THROWLINE, FxArgs.builder().vector("to", end.center().position())
            .integer("length", cells.size()).integer("ticks", getConfig().layTicks).id("block", unit.type()).build()),
        FxPriority.GAMEPLAY, FxKind.AESTHETIC, player,
        (FxEmitter plain) -> plain.line(Particles.dust(SkillMaterial.ARCHITECT_CHALK, 0.8F), end.center().x(), end.center().y(),
            end.center().z(), Math.min(48, cells.size() * 2)).sound(Sounds.BLOCK_STONE_PLACE, 0.7F, 1F));
    AxesKit.plainSound(this, end.center(), player, Id.minecraft("block.wood.hit"), 0.8F, 0.8F);
    HudStatus.cooldown(player, this, cooldownMillis(use.level()));
    return Outcome.QUIET;
  }

  /** Lays one tick's share of the line; the line ends at the first refused or unpaid block. */
  private void lay(PlayerRef player, ArchitectPlacement placement, List<BlockRef> part, ItemRef unit, AtomicBoolean stopped) {
    for (BlockRef cell : part) {
      if (stopped.get() || !player.isOnline()) {
        return;
      }
      if (!cell.world().isInsideBorder(cell.center().position())) {
        stopped.set(true);
        return;
      }
      if (!AxesArchitectBuild.open(cell) || AxesArchitectBuild.occupied(cell)) {
        continue;
      }
      if (!canBlockPlace(player, cell.location()) || !placement.place(player, cell, unit)) {
        stopped.set(true);
        return;
      }
    }
  }

  /** The block under the thrower's feet, or their eye block when they look up past the configured angle. */
  private BlockRef start(PlayerRef player) {
    Loc feet = player.location();
    if (-feet.pitch() > getConfig().lookUpDegrees) {
      Loc eye = player.eyeLocation();
      return eye.world().blockAt(eye.blockX(), eye.blockY(), eye.blockZ());
    }
    return feet.world().blockAt(feet.blockX(), (int) Math.floor(feet.y() - 0.01D), feet.blockZ());
  }

  @ConfigDescription("A plain axe throw with a block in the off hand lays a straight line of it to where the axe sticks.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Longest line in blocks at levels 1, 2 and 3.", impact = "Higher values span wider gaps.")
    int[] rangeByLevel = {24, 36, 48};
    @ConfigDoc(value = "Ticks the line takes to lay, from the thrower outward.", impact = "Lower values lay it faster and load the server more per tick.")
    int layTicks = 4;
    @ConfigDoc(value = "Degrees above level the thrower must look for the line to start at their eyes.", impact = "Lower values start more lines at eye height.")
    double lookUpDegrees = 30D;

    public Config() {
      cooldownMillisByLevel = new long[]{4_000L, 3_000L, 2_000L};
    }
  }
}
