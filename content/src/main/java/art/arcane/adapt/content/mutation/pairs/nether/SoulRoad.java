package art.arcane.adapt.content.mutation.pairs.nether;

import art.arcane.adapt.api.attribute.AdaptAttributeService;
import art.arcane.adapt.api.attribute.Attributes;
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
import art.arcane.adapt.api.xp.XpProvenance;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.NetherDeclarations;
import art.arcane.adapt.platform.entity.AttributeOperation;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.PlayerMoveEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.world.BlockRef;

import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Nether leading Architect, second ability: soul sand and soul soil you placed yourself make a fast lane, carrying you
 * faster than Soul Strider carries you on wild soul ground.
 */
public final class SoulRoad extends PairAbility<SoulRoad.Config> {
  private static final Set<Id> SOUL = Set.of(Id.minecraft("soul_sand"), Id.minecraft("soul_soil"));
  private static final String SLOT = "soul-road";
  private static final int ROAD_TICKS = 20;
  private final Map<UUID, Long> onRoad = new ConcurrentHashMap<>();

  public SoulRoad(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("soul_soil"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, "x" + Format.f(byLevel(getConfig().multiplierByLevel, level), 2), 1);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerMoveEvent e) {
    PlayerRef player = e.player();
    if (!e.changedBlock() || !player.isSprinting() || getActiveLevel(player) <= 0) {
      return;
    }
    BlockRef below = player.world().blockAt(player.location()).relative(0, -1, 0);
    if (!SOUL.contains(below.type()) || !XpProvenance.wasPlaced(below)) {
      return;
    }
    Long until = onRoad.get(player.uuid());
    if (until == null || until < System.currentTimeMillis()) {
      fire(player, null, below.center(), false);
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    onRoad.remove(e.player().uuid());
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    double bonus = getConfig().soulStriderSpeed * byLevel(getConfig().multiplierByLevel, use.level());
    AdaptAttributeService.get().applyTimed(player, getId().toString(), SLOT, Attributes.MOVEMENT_SPEED, bonus,
        AttributeOperation.ADD_MULTIPLIED_BASE, ROAD_TICKS);
    onRoad.put(player.uuid(), System.currentTimeMillis() + (ROAD_TICKS * 50L) - 100L);
    cue(player, new FxCue(NetherDeclarations.Cues.SOUL_ROAD, FxArgs.EMPTY), FxPriority.TRAIL, FxKind.AESTHETIC, player,
        (FxEmitter fallback) -> {
        });
    return Outcome.lasting(player, ROAD_TICKS);
  }

  @ConfigDescription("Soul ground you placed yourself carries you faster than wild soul ground.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Soul Strider's speed bonus on soul ground, as a share of base speed.", impact = "Higher values make every level faster.")
    double soulStriderSpeed = 0.2D;
    @ConfigDoc(value = "How much your own soul road multiplies that bonus, at levels 1, 2 and 3.", impact = "Higher values run faster on your roads.")
    double[] multiplierByLevel = {1.25D, 1.5D, 2D};
  }
}
