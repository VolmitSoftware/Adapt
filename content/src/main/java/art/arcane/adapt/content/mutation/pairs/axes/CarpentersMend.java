package art.arcane.adapt.content.mutation.pairs.axes;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.attribute.AdaptAttributeService;
import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.PlatformNeed;
import art.arcane.adapt.api.content.ReceiveCancelledEvents;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.axe.AxeFidelity;
import art.arcane.adapt.content.adaptation.golemancy.OwnedGolems;
import art.arcane.adapt.content.golem.GolemHandle;
import art.arcane.adapt.content.golem.GolemancyRuntime;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.AxesDeclarations;
import art.arcane.adapt.platform.entity.AttributeOperation;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;

import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Axes leading Golemancy, third ability: a swing of your axe at one of your own golems mends it instead of hurting it,
 * and your golems add to the Sunder stacks you have on the creatures they hit.
 */
public final class CarpentersMend extends PairAbility<CarpentersMend.Config> {
  private static final String SLOT = "mend";
  private static final Id OAK_LOG = Id.minecraft("oak_log");
  private final Map<UUID, Long> mended = new ConcurrentHashMap<>();

  public CarpentersMend(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("smithing_table"));
    needs(PlatformNeed.attribute(Attributes.MAX_ABSORPTION));
  }

  @Override
  public void unregister() {
    mended.clear();
    super.unregister();
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().healByLevel, level), 0), 1);
    statLore(v, Format.duration(byLevel(getConfig().spacingMillisByLevel, level), 0), 2);
  }

  /** The two things this ability listens for: your axe hitting your golem, and your golem hitting a creature. */
  @ReceiveCancelledEvents
  @Handle(priority = EventPriority.HIGHEST, ignoreCancelled = false)
  public void on(EntityDamageByEntityEvent e) {
    if (e.causingEntity() instanceof PlayerRef player && e.damager().uuid().equals(player.uuid())) {
      swing(e, player);
    } else if (!e.isCancelled() && e.damage() > 0D && e.damager().has(EntityTrait.GOLEM)) {
      strike(e);
    }
  }

  private void swing(EntityDamageByEntityEvent e, PlayerRef player) {
    if (getActiveLevel(player) <= 0 || !OwnedGolems.ownedBy(e.entity(), player.uuid())
        || !AxesKit.countsAsAxe(player, player.inventory().mainHand())) {
      return;
    }
    e.setCancelled(true);
    fire(player, e.entity(), e.entity().location(), false, new Swing((LivingRef) e.entity()));
  }

  private void strike(EntityDamageByEntityEvent e) {
    Optional<GolemHandle> handle = GolemancyRuntime.handle(e.damager());
    if (handle.isEmpty() || !(e.entity() instanceof LivingRef victim) || victim instanceof PlayerRef) {
      return;
    }
    PlayerRef owner = AdaptApi.platform().host().player(handle.get().owner());
    if (owner == null || getActiveLevel(owner) <= 0) {
      return;
    }
    fire(owner, victim, victim.location(), false, new Strike(victim));
  }

  @Override
  public Outcome run(BlockUse use) {
    Swing swing = context(Swing.class);
    if (swing != null) {
      return mend(use.player(), swing.golem(), use.level());
    }
    Strike strike = context(Strike.class);
    if (strike != null && AxesKit.sunderStacks(use.player(), strike.victim()) > 0
        && AxesKit.addSunder(use.player(), strike.victim(), getConfig().golemHitStacks) > 0) {
      return Outcome.QUIET;
    }
    return Outcome.MISSED;
  }

  private Outcome mend(PlayerRef player, LivingRef golem, int level) {
    Config c = getConfig();
    long now = AdaptApi.clock().millis();
    Long last = mended.get(golem.uuid());
    if (last != null && now - last < byLevel(c.spacingMillisByLevel, level)) {
      return Outcome.MISSED;
    }
    if (mended.size() > c.trackedGolems) {
      mended.clear();
    }
    mended.put(golem.uuid(), now);
    golem.heal(golem.maxHealth() * byLevel(c.healByLevel, level));
    AdaptAttributeService.get().applyTimed(golem, getId().toString(), SLOT, Attributes.MAX_ABSORPTION, c.absorption,
        AttributeOperation.ADD_VALUE, c.absorptionTicks);
    golem.setAbsorption(Math.max(golem.absorption(), c.absorption));
    AxeFidelity.layer(golem, AxesDeclarations.LAYER_BARK, (int) Math.ceil(c.absorption / c.absorptionPerPlate), (int) c.absorptionTicks);
    Loc at = golem.location();
    AxesKit.cue(this, golem, AxesDeclarations.CUE_CARPENTERS_MEND, FxArgs.EMPTY, FxPriority.COMBAT, player,
        () -> fx(at, FxPriority.COMBAT, FxKind.AESTHETIC, player)
            .particle(Particles.blockCrack(AdaptApi.platform().host().items().blockState(OAK_LOG)), 10, 0D, golem.height() * 0.6D, 0D, 0.4D, 0.06D)
            .sound(Sounds.BLOCK_ANVIL_HIT, 0.5F, 1.5F));
    return Outcome.QUIET;
  }

  private record Swing(LivingRef golem) {
  }

  private record Strike(LivingRef victim) {
  }

  @ConfigDescription("An axe swing at your own golem mends it with bark; your golems add to the Sunder stacks you have on what they hit.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Share of its maximum health a mended golem regains at levels 1, 2 and 3.", impact = "Higher values mend golems faster.")
    double[] healByLevel = {0.2D, 0.3D, 0.4D};
    @ConfigDoc(value = "Absorption points a mended golem gains.", impact = "Higher values pad the golem more.")
    double absorption = 6D;
    @ConfigDoc(value = "Ticks the absorption lasts.", impact = "Higher values keep the padding longer.")
    long absorptionTicks = 200L;
    @ConfigDoc(value = "Absorption points one bark plate on the golem stands for.", impact = "Higher values show fewer plates for the same padding.")
    double absorptionPerPlate = 4D;
    @ConfigDoc(value = "Milliseconds before the same golem can be mended again at levels 1, 2 and 3.", impact = "Lower values let one golem be mended more often.")
    long[] spacingMillisByLevel = {6_000L, 5_000L, 4_000L};
    @ConfigDoc(value = "Sunder stacks one hit of your golem adds on a creature that already carries your Sunder.", impact = "Higher values let golems strip armor faster.")
    int golemHitStacks = 1;
    @ConfigDoc(value = "Most golems whose mend spacing is remembered before it is reset.", impact = "Higher values remember more golems.")
    int trackedGolems = 64;
  }
}
