package art.arcane.adapt.content.mutation.pairs.pickaxe;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.viewer.MarkPort;
import art.arcane.adapt.api.viewer.MarkStyle;
import art.arcane.adapt.api.viewer.ViewerDisplayPort;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.PickaxesDeclarations;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.block.BlockBreakEvent;
import art.arcane.adapt.platform.value.Box;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.BlockStateRef;

/**
 * Pickaxes leading Hunter, first ability: a Tunnel Bore or Veinminer break shows you the hostile mobs nearby through
 * the rock for a moment, outlined only for you like a Blood Trail mark.
 */
public final class StoneListener extends PairAbility<StoneListener.Config> {
  private static final Id OUTLINE = Id.minecraft("red_stained_glass");
  private static final Rgb RED = new Rgb(200, 30, 30);

  public StoneListener(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("sculk_sensor"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, byLevel(getConfig().radiusByLevel, level), 1);
    statLore(v, Format.duration(byLevel(getConfig().shownTicksByLevel, level) * 50L, 0), 2);
  }

  @LearnerOnly(Actor.PLAYER)
  @Handle(priority = EventPriority.MONITOR)
  public void on(BlockBreakEvent e) {
    if (e.protectionProbe()) {
      return;
    }
    PlayerRef player = e.player();
    if (getActiveLevel(player) <= 0 || (!PickaxeSignals.boreBreak(e) && !PickaxeSignals.veinBreak(e))) {
      return;
    }
    PickaxeSignals.afterBore(player, () -> fire(player, null, player.location(), false));
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    BlockStateRef outline = AdaptApi.platform().host().items().blockState(OUTLINE);
    if (outline == null) {
      return Outcome.MISSED;
    }
    double radius = byLevel(getConfig().radiusByLevel, use.level());
    int ticks = byLevel(getConfig().shownTicksByLevel, use.level());
    Loc at = player.location();
    MarkPort marks = MarkPort.current();
    boolean drawn = marks.renders(player);
    if (drawn) {
      cue(at.add(0D, 0.1D, 0D), new FxCue(PickaxesDeclarations.CUE_STONE_LISTENER, FxArgs.builder()
          .number("radius", radius).build()), FxPriority.GAMEPLAY, FxKind.AESTHETIC, player, (FxEmitter fx) -> {
          });
    }
    int shown = 0;
    for (EntityRef entity : player.nearbyEntities(radius, radius, radius)) {
      if (shown >= getConfig().maxMobs) {
        break;
      }
      if (!entity.has(EntityTrait.MONSTER) || !entity.isValid() || entity.isDead()) {
        continue;
      }
      if (drawn && marks.entity(getId().toString(), "mob-" + entity.entityId(), player, entity,
          MarkStyle.outline(new Rgb(220, 60, 60)).seenThroughWalls(), ticks)) {
        shown++;
        continue;
      }
      Box box = entity.boundingBox();
      ViewerDisplayPort.current().showCuboid(getId().toString(), "mob-" + entity.entityId(), player,
          new Loc(at.world(), box.minX(), box.minY(), box.minZ()), new Vec3(box.widthX(), box.height(), box.widthZ()),
          outline, RED, ticks);
      shown++;
    }
    return shown > 0 ? Outcome.INSTANT : Outcome.MISSED;
  }

  @ConfigDescription("Tunnel Bore and Veinminer breaks show you the hostile mobs nearby through the rock.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Blocks around you mobs are shown within at levels 1, 2 and 3.", impact = "Higher values warn of mobs farther off.")
    int[] radiusByLevel = {6, 9, 12};
    @ConfigDoc(value = "Ticks the outlines stay at levels 1, 2 and 3.", impact = "Higher values keep mobs visible longer.")
    int[] shownTicksByLevel = {100, 160, 200};
    @ConfigDoc(value = "Most mobs outlined at once.", impact = "Higher values show crowds in full but send more displays.")
    int maxMobs = 12;

    public Config() {
      cooldownMillisByLevel = new long[]{8000L, 6000L, 4000L};
    }
  }
}
