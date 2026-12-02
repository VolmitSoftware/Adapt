package art.arcane.adapt.content.mutation.pairs.taming;

import art.arcane.adapt.content.adaptation.blocking.BlockingShields;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.viewer.LayerSpec;
import art.arcane.adapt.content.adaptation.axe.AxeShieldSplitter;
import art.arcane.adapt.content.adaptation.axe.AxeSunderMarks;
import art.arcane.adapt.content.adaptation.axe.upgraded.SunderingCleave;
import art.arcane.adapt.content.adaptation.blocking.GuardFx;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.TamingDeclarations;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.value.Id;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Taming leading Axes, first ability: your pets' bites strip armor as Sunder stacks, up to part of its cap, and a bite
 * on a player holding up a shield knocks the shield out for a few seconds.
 */
public final class SunderingBite extends PairAbility<SunderingBite.Config> {
  private static final Id SHIELD = Id.minecraft("shield");
  private final AxeSunderMarks marks = new AxeSunderMarks(this, Id.adapt("signature-sundering-bite"),
      (LivingRef target) -> { }, (PlayerRef owner) -> { });
  private final Map<UUID, Long> shieldStruck = new ConcurrentHashMap<>();

  public SunderingBite(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("stone_axe"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().capShareByLevel, level), 0), 1);
    statLore(v, Format.duration(byLevel(getConfig().shieldTicksByLevel, level) * 50D, 1), 2);
  }

  @Override
  public void unregister() {
    marks.clear();
    shieldStruck.clear();
    super.unregister();
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDamageByEntityEvent e) {
    if (e.isCancelled()) {
      return;
    }
    LivingRef pet = PetEvents.biter(e);
    PlayerRef owner = PetEvents.owner(pet);
    if (owner != null && getActiveLevel(owner) > 0) {
      fire(owner, (LivingRef) e.entity(), e.entity().location(), false);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    LivingRef victim = use.target();
    PlayerRef owner = use.player();
    if (victim == null) {
      return Outcome.MISSED;
    }
    boolean landed = false;
    SunderingCleave cleave = PairAbility.owned(SunderingCleave.ID, SunderingCleave.class);
    int cleaveLevel = cleave == null || !cleave.isEnabled() ? 0 : cleave.getActiveLevel(owner);
    if (cleaveLevel > 0) {
      int cap = Math.max(1, (int) Math.round(cleave.getMaxStacks(cleaveLevel) * byLevel(getConfig().capShareByLevel, use.level())));
      marks.apply(owner, victim, cap, cleave.getShredPerStack(cleaveLevel), getConfig().toughnessRatio, getConfig().shredTicks);
      GuardFx.layer(victim, LayerSpec.of(TamingDeclarations.LAYER_CRACK).forTicks((int) getConfig().shredTicks));
      landed = true;
    }
    if (victim instanceof PlayerRef blocker && blocking(blocker) && PetEvents.level(AxeShieldSplitter.ID, owner) > 0) {
      long now = System.currentTimeMillis();
      Long last = shieldStruck.get(blocker.uuid());
      if (last == null || now - last >= getConfig().shieldGapMillis) {
        shieldStruck.put(blocker.uuid(), now);
        int ticks = byLevel(getConfig().shieldTicksByLevel, use.level());
        blocker.setCooldown(SHIELD, Math.max(blocker.cooldownTicks(SHIELD), ticks));
        cue(blocker.location().add(0, 1, 0), new FxCue(TamingDeclarations.CUE_SHIELD_SUNDER,
                FxArgs.builder().vector("direction", blocker.location().direction()).build()),
            FxPriority.COMBAT, FxKind.AESTHETIC, owner,
            (FxEmitter fallback) -> fallback.burst(Particles.CRIT, 8, 0.3D));
        landed = true;
      }
    }
    return landed ? Outcome.INSTANT : Outcome.MISSED;
  }

  private static boolean blocking(PlayerRef player) {
    return player.isHandRaised() && BlockingShields.isShield(player.activeItem());
  }

  @ConfigDescription("Your pets' bites strip armor as Sunder does and knock raised shields out.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Share of Sunder's stack cap a pet's bites reach at levels 1, 2 and 3.", impact = "Higher values strip more armor.")
    double[] capShareByLevel = {0.5D, 0.75D, 1D};
    @ConfigDoc(value = "Toughness stripped per point of armor stripped.", impact = "Higher values strip more toughness.")
    double toughnessRatio = 0.5D;
    @ConfigDoc(value = "Ticks the stripped armor stays gone.", impact = "Higher values keep targets exposed longer.")
    int shredTicks = 120;
    @ConfigDoc(value = "Ticks a bite knocks a raised shield out at levels 1, 2 and 3.", impact = "Higher values keep the shield down longer.")
    int[] shieldTicksByLevel = {60, 80, 100};
    @ConfigDoc(value = "Time before the same target's shield can be knocked out again, in milliseconds.", impact = "Lower values knock shields out more often.")
    long shieldGapMillis = 10_000L;
  }
}
