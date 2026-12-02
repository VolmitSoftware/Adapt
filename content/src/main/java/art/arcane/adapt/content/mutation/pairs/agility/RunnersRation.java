package art.arcane.adapt.content.mutation.pairs.agility;

import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.RunningUse;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.api.viewer.ClientStatePort;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.PlayerItemConsumeEvent;
import art.arcane.adapt.platform.value.Id;

import java.util.Set;

/**
 * Agility leading Crafting, second ability: crafted food eaten mid sprint keeps you sprinting and gives the stride back
 * with a short burst of Speed, so a meal on the run costs you no pace.
 */
public final class RunnersRation extends PairAbility<RunnersRation.Config> {
  private static final int KEEP_SPRINT_TICKS = 40;
  private static final Id CUE_CRUMBS = Id.adapt("agility/runners_ration");
  private static final Id SPEED = Id.minecraft("speed");
  private static final Set<Id> CRAFTED = Set.of(Id.minecraft("bread"), Id.minecraft("cookie"), Id.minecraft("pumpkin_pie"),
      Id.minecraft("mushroom_stew"), Id.minecraft("rabbit_stew"), Id.minecraft("beetroot_soup"),
      Id.minecraft("suspicious_stew"), Id.minecraft("golden_carrot"), Id.minecraft("golden_apple"), Id.minecraft("cake"));

  private final RunningUse runs = new RunningUse(playerState());

  public RunnersRation(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("bread"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.duration(byLevel(getConfig().speedTicksByLevel, level) * 50L, 1), 1);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerInteractEvent e) {
    if (getActiveLevel(e.player()) > 0 && e.player().isSprinting() && e.item() != null && CRAFTED.contains(e.item().type())) {
      ClientStatePort.current().keepSprint(e.player(), KEEP_SPRINT_TICKS);
    }
    if (getActiveLevel(e.player()) > 0) {
      runs.mark(e, (PlayerInteractEvent use) -> CRAFTED.contains(use.item().type()));
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerItemConsumeEvent e) {
    PlayerRef player = e.player();
    if (CRAFTED.contains(e.item().type()) && getActiveLevel(player) > 0 && (runs.take(player) != null || player.isSprinting())) {
      AdaptApi.scheduler().runEntity(player, () -> fire(player, null, player.location(), false), 1L);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    player.setSprinting(true);
    int ticks = (int) byLevel(getConfig().speedTicksByLevel, use.level());
    player.addEffect(EffectInstance.of(SPEED, ticks, 0).withParticles(false));
    cue(player, AgilityMoves.cue(CUE_CRUMBS, this), FxPriority.GAMEPLAY, FxKind.AESTHETIC, player, (FxEmitter fx) -> fx.burst(Particles.HAPPY_VILLAGER, 4, 0.3D));
    return Outcome.lasting(player, ticks);
  }

  @ConfigDescription("Crafted food eaten mid sprint keeps the sprint and gives a short Speed burst.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Ticks of Speed after a meal on the run at levels 1, 2 and 3.", impact = "Higher values carry the pace longer.")
    long[] speedTicksByLevel = {25L, 40L, 50L};
  }
}
