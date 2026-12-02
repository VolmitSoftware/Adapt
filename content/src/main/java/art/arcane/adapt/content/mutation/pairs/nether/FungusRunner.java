package art.arcane.adapt.content.mutation.pairs.nether;

import art.arcane.adapt.api.attribute.AdaptAttributeService;
import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.axe.AxeFidelity;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.NetherDeclarations;
import art.arcane.adapt.platform.entity.AttributeOperation;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.EntityExhaustionEvent;
import art.arcane.adapt.platform.event.player.PlayerMoveEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.value.Id;

import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Nether leading Agility, third ability: a meal from Crimson Feast fills your legs. For a while after, sprinting in
 * the Nether costs no hunger, and you run fast on netherrack and basalt as Soul Strider runs on soul sand.
 */
public final class FungusRunner extends FeastAbility<FungusRunner.Config> {
  private static final String SLOT = "fungus-runner";
  private static final Set<Id> STRIDE = Set.of(Id.minecraft("netherrack"), Id.minecraft("basalt"),
      Id.minecraft("polished_basalt"), Id.minecraft("smooth_basalt"), Id.minecraft("soul_sand"), Id.minecraft("soul_soil"));
  private final Map<UUID, Long> fedUntil = new ConcurrentHashMap<>();
  private final Map<UUID, Long> sped = new ConcurrentHashMap<>();

  public FungusRunner(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("crimson_fungus"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.duration(byLevel(getConfig().windowMillisByLevel, level), 0), 1);
    statLore(v, Format.pc(getConfig().strideSpeed, 0), 2);
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(EntityExhaustionEvent e) {
    if (e.reason() == EntityExhaustionEvent.Reason.SPRINT && fed(e.player()) && NetherKit.inNether(e.player())) {
      e.setCancelled(true);
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerMoveEvent e) {
    PlayerRef player = e.player();
    if (fedUntil.isEmpty() || !e.changedBlock() || !player.isSprinting() || !fed(player)
        || !STRIDE.contains(player.world().blockAt(player.location()).relative(0, -1, 0).type())) {
      return;
    }
    long now = System.currentTimeMillis();
    Long last = sped.get(player.uuid());
    if (last != null && now - last < 1000L) {
      return;
    }
    sped.put(player.uuid(), now);
    AdaptAttributeService.get().applyTimed(player, getId().toString(), SLOT, Attributes.MOVEMENT_SPEED, getConfig().strideSpeed,
        AttributeOperation.ADD_MULTIPLIED_BASE, 30L);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    fedUntil.remove(e.player().uuid());
    sped.remove(e.player().uuid());
  }

  @Override
  public Outcome run(BlockUse use) {
    if (eaten() == null) {
      return Outcome.MISSED;
    }
    PlayerRef player = use.player();
    long millis = byLevel(getConfig().windowMillisByLevel, use.level());
    fedUntil.put(player.uuid(), System.currentTimeMillis() + millis);
    AxeFidelity.cue(this, player, NetherDeclarations.Cues.SPORE_FEET, FxArgs.EMPTY, FxPriority.TRANSITION,
        FxKind.FUNCTIONAL, player,
        () -> fx(player.location(), FxPriority.TRANSITION, FxKind.FUNCTIONAL, player).burst(Particles.CRIMSON_SPORE, 8,
        0.5D));
    return Outcome.lasting(player, (int) (millis / 50L));
  }

  private boolean fed(PlayerRef player) {
    Long until = fedUntil.get(player.uuid());
    return until != null && until >= System.currentTimeMillis();
  }

  @ConfigDescription("A Nether plant meal lets you sprint without hunger in the Nether and run fast on Nether stone.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "How long the meal lasts, in milliseconds, at levels 1, 2 and 3.", impact = "Higher values keep your legs full longer.")
    long[] windowMillisByLevel = {30_000L, 60_000L, 90_000L};
    @ConfigDoc(value = "Speed bonus while sprinting on netherrack, basalt and soul ground, as a share of base speed.", impact = "Higher values run faster.")
    double strideSpeed = 0.2D;
  }
}
