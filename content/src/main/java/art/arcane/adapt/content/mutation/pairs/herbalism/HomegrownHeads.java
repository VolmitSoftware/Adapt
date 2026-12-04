package art.arcane.adapt.content.mutation.pairs.herbalism;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.declare.Declarations;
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
import art.arcane.adapt.content.adaptation.golemancy.GolemFrostFrame;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.HerbalismDeclarations;
import art.arcane.adapt.platform.entity.ItemEntityRef;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.block.BlockDropItemEvent;
import art.arcane.adapt.platform.event.block.BlockPlaceEvent;
import art.arcane.adapt.platform.event.entity.CreatureSpawnEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;

import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Herbalism leading Golemancy, third ability: while you hold pumpkins you grew and harvested yourself, a snow golem you
 * build for Frost Frame starts with more health. Each golem spends one of your own pumpkins.
 */
public final class HomegrownHeads extends PairAbility<HomegrownHeads.Config> {
  private static final Id PUMPKIN = Id.minecraft("pumpkin");
  private static final Id SNOW_GOLEM = Id.minecraft("snow_golem");
  private static final Set<Id> HEADS = Set.of(Id.minecraft("carved_pumpkin"), Id.minecraft("jack_o_lantern"));
  private static final long BUILD_WINDOW_MILLIS = 2_000L;
  private static final double BUILD_REACH_SQUARED = 9D;
  private final HerbalismG1Parts.Tally grown = new HerbalismG1Parts.Tally();
  private final Map<UUID, Head> heads = new ConcurrentHashMap<>();

  public HomegrownHeads(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("carved_pumpkin"));
    requires(GolemFrostFrame.ID);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().healthBonusByLevel, level), 0), 1);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(BlockDropItemEvent e) {
    PlayerRef player = e.player();
    if (player == null || !PUMPKIN.equals(e.brokenState().type()) || getActiveLevel(player) <= 0
        || Mutations.farmed(e.block())) {
      return;
    }
    if (!Declarations.registered()) {
      grown.add(player, PUMPKIN, 1);
      return;
    }
    for (ItemEntityRef item : e.items()) {
      ItemRef stack = item.item();
      if (PUMPKIN.equals(stack.type()) && HerbalismDeclarations.HOMEGROWN.write(stack, player.uuid())) {
        item.setItem(stack);
      }
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(BlockPlaceEvent e) {
    PlayerRef player = e.player();
    if (Declarations.registered() && PUMPKIN.equals(e.block().type()) && getActiveLevel(player) > 0
        && HerbalismDeclarations.HOMEGROWN.read(e.itemInHand()).map(player.uuid()::equals).orElse(false)) {
      grown.add(player, PUMPKIN, 1);
      return;
    }
    if (HEADS.contains(e.block().type()) && getActiveLevel(player) > 0 && grown.of(player, PUMPKIN) > 0) {
      heads.put(player.uuid(), new Head(e.block().center(), System.currentTimeMillis()));
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(CreatureSpawnEvent e) {
    if (e.reason() != CreatureSpawnEvent.Reason.BUILD_SNOWMAN || !SNOW_GOLEM.equals(e.entity().type())) {
      return;
    }
    long now = System.currentTimeMillis();
    for (Map.Entry<UUID, Head> entry : heads.entrySet()) {
      Head head = entry.getValue();
      if (now - head.at() > BUILD_WINDOW_MILLIS) {
        heads.remove(entry.getKey(), head);
        continue;
      }
      Loc spawned = e.location();
      if (spawned.sameWorld(head.where()) && spawned.distanceSquared(head.where()) <= BUILD_REACH_SQUARED) {
        heads.remove(entry.getKey(), head);
        PlayerRef player = AdaptApi.platform().host().player(entry.getKey());
        if (player != null) {
          // The golem joins the world only after its spawn event, so it is a valid target from the next tick.
          AdaptApi.scheduler().runAt(spawned, () -> fire(player, e.entity(), spawned, false), 1L);
        }
        return;
      }
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    heads.remove(e.player().uuid());
  }

  @Override
  public Outcome run(BlockUse use) {
    LivingRef golem = use.target();
    PlayerRef player = use.player();
    if (golem == null || grown.of(player, PUMPKIN) <= 0 || HerbalismParts.level(GolemFrostFrame.ID, player) <= 0) {
      return Outcome.MISSED;
    }
    grown.add(player, PUMPKIN, -1);
    double health = golem.attributeBase(Attributes.MAX_HEALTH) * (1D + byLevel(getConfig().healthBonusByLevel, use.level()));
    golem.setAttributeBase(Attributes.MAX_HEALTH, health);
    golem.setHealth(health);
    cue(golem.location().add(0D, 1D, 0D), new FxCue(Id.adapt("herbalism/pumpkin_wake"), FxArgs.EMPTY), FxPriority.TRANSITION, FxKind.AESTHETIC, player,
        (FxEmitter emitter) -> emitter
            .particle(Particles.SNOWFLAKE, 12, 0, 0.5D, 0, 0.5D, 0.02D));
    return Outcome.INSTANT;
  }

  private record Head(Loc where, long at) {
  }

  @ConfigDescription("A snow golem built while you hold your own grown pumpkins starts with more health.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Extra health share the golem starts with at levels 1, 2 and 3, from 0 to 1.", impact = "Higher values make homegrown golems tougher.")
    double[] healthBonusByLevel = {0.2D, 0.35D, 0.5D};
  }
}
