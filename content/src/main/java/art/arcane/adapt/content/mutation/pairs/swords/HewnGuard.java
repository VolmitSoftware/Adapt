package art.arcane.adapt.content.mutation.pairs.swords;

import art.arcane.adapt.api.attribute.AdaptAttributeService;
import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.content.adaptation.axe.AxeBarkHide;
import art.arcane.adapt.content.adaptation.sword.SwordsPairCues;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.AttributeOperation;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDeathEvent;
import art.arcane.adapt.platform.value.Id;
import org.jetbrains.annotations.Nullable;

/** Swords leading Axes, third ability: a sword kill adds a Bark Hide stack, as chopping a log would. */
public final class HewnGuard extends PairAbility<HewnGuard.Config> {
  private static final String BARK_SLOT = "bark";

  public HewnGuard(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("oak_log"));
    requires(AxeBarkHide.ID);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, byLevel(getConfig().maxStacksByLevel, level), 1);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDeathEvent e) {
    PlayerRef killer = SwordsKit.swordKiller(e);
    if (killer == null || getActiveLevel(killer) <= 0 || barkHide(killer) == null) {
      return;
    }
    fire(killer, null, killer.location(), false);
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    AxeBarkHide bark = barkHide(player);
    if (bark == null) {
      return Outcome.MISSED;
    }
    int barkLevel = bark.getActiveLevel(player);
    long now = System.currentTimeMillis();
    int grace = bark.getGracePeriodTicks(barkLevel);
    AxeBarkHide.BarkState state = bark.states.get(player.uuid());
    int current = AxeBarkHide.currentStacks(state, now, grace * 50L);
    int cap = Math.min(bark.getAbsorptionCap(barkLevel), byLevel(getConfig().maxStacksByLevel, use.level()));
    if (current >= cap) {
      return Outcome.MISSED;
    }
    int next = current + 1;
    bark.states.put(player.uuid(), new AxeBarkHide.BarkState(next, now, false));
    double points = AxeBarkHide.absorptionPoints(next);
    if (player.hasAttribute(Attributes.MAX_ABSORPTION) || AdaptAttributeService.get().isEmulated(Attributes.MAX_ABSORPTION)) {
      AdaptAttributeService.get().applyTimed(player, bark.getId().toString(), BARK_SLOT, Attributes.MAX_ABSORPTION, points,
          AttributeOperation.ADD_VALUE, grace);
    }
    player.setAbsorption(Math.max(player.absorption(), points));
    cue(player.location().add(0, 1, 0), FxCue.of(SwordsPairCues.HEWN_GUARD), FxPriority.TRANSITION, FxKind.AESTHETIC, player,
        (FxEmitter emitter) -> emitter
        .particle(Particles.WAX_ON, 6, 0.3D, 0.5D, 0.3D, 0.02D, 0D));
    return Outcome.INSTANT;
  }

  private static @Nullable AxeBarkHide barkHide(PlayerRef player) {
    AxeBarkHide bark = PairAbility.owned(AxeBarkHide.ID, AxeBarkHide.class);
    return bark == null || !bark.isEnabled() || bark.getActiveLevel(player) <= 0 ? null : bark;
  }

  @ConfigDescription("Sword kills add a Bark Hide stack, as if you had chopped a log.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Most Bark Hide stacks sword kills build, at levels 1, 2 and 3; Bark Hide's own cap still holds.", impact = "Higher values let a fight wrap you in more absorption.")
    int[] maxStacksByLevel = {2, 3, 4};
  }
}
