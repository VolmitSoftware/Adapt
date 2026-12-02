package art.arcane.adapt.content.mutation.pairs.golemancy;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.AdaptParticles;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.golem.GolemHandle;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.GolemancyDeclarations;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.block.BlockBreakEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;

import java.util.List;

/** Golemancy leading Axes, third ability: your golems mend a little for every log you break with an axe near them. */
public final class TimberMending extends PairAbility<TimberMending.Config> {
  public TimberMending(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("oak_log"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().healByLevel, level), 0), 1);
  }

  @Override
  public boolean paysOut() {
    return true;
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(BlockBreakEvent e) {
    PlayerRef player = e.player();
    if (e.isCancelled() || player == null || !ItemKinds.isLog(e.block().type()) || !ItemKinds.isAxe(player.inventory().mainHand())
        || getActiveLevel(player) <= 0) {
      return;
    }
    fire(player, null, e.block().center(), Mutations.farmed(e.block()));
  }

  @Override
  public Outcome run(BlockUse use) {
    List<GolemHandle> hurt = Golems.near(use.player().uuid(), use.center(), getConfig().radius,
        (GolemHandle h) -> h.entity().health() < h.entity().maxHealth());
    if (hurt.isEmpty()) {
      return Outcome.MISSED;
    }
    double heal = byLevel(getConfig().healByLevel, use.level());
    for (GolemHandle golem : hurt.subList(0, Math.min(hurt.size(), getConfig().maxGolems))) {
      MobRef body = golem.entity();
      AdaptApi.scheduler().runEntity(body, () -> {
        body.heal(heal);
        Loc top = body.location().add(0, body.height(), 0);
        cue(top, GolemCues.tether(top, use.center(), AdaptParticles.WOODCHIP.type()), FxPriority.AMBIENT, FxKind.AESTHETIC, use.player(),
            (FxEmitter emitter) -> emitter.burst(Particles.HAPPY_VILLAGER, 3, 0.3D));
      });
    }
    return Outcome.INSTANT;
  }

  @ConfigDescription("Your golems mend a little for every log you break with an axe near them.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Health each hurt golem nearby heals per log at levels 1, 2 and 3.", impact = "Higher values patch golems up faster.")
    double[] healByLevel = {2D, 3D, 4D};
    @ConfigDoc(value = "Blocks from the log within which golems mend.", impact = "Higher values mend golems farther away.")
    double radius = 12D;
    @ConfigDoc(value = "Most golems one log mends.", impact = "Higher values mend bigger groups.")
    int maxGolems = 8;
  }
}
