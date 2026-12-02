package art.arcane.adapt.content.mutation.pairs.golemancy;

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
import art.arcane.adapt.api.viewer.LayerPort;
import art.arcane.adapt.api.viewer.LayerSpec;
import art.arcane.adapt.content.adaptation.axe.AxeCleave;
import art.arcane.adapt.content.adaptation.axe.AxeSunder;
import art.arcane.adapt.content.adaptation.axe.AxeSunderMarks;
import art.arcane.adapt.content.golem.GolemBody;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.GolemancyDeclarations;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;

import java.util.ArrayList;
import java.util.List;

/**
 * Golemancy leading Axes, second ability: an iron golem's punch leaves Sunder on what it hits and, with your Cleave,
 * sweeps a share of the blow through your Cleave cone in front of it.
 */
public final class GolemCleave extends PairAbility<GolemCleave.Config> {
  private static final int SWEEP_TICKS = 6;
  private static final ThreadLocal<Boolean> CLEAVING = ThreadLocal.withInitial(() -> false);
  private final AxeSunderMarks marks = new AxeSunderMarks(this, Id.adapt("golem-cleave-sunder"), (LivingRef target) -> { },
      (PlayerRef owner) -> { });

  public GolemCleave(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("stone_axe"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().sunderCapByLevel, level), 0), 1);
    statLore(v, Format.pc(byLevel(getConfig().coneShareByLevel, level), 0), 2);
  }

  @Override
  public void unregister() {
    marks.clear();
    super.unregister();
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDamageByEntityEvent e) {
    if (CLEAVING.get()) {
      return;
    }
    Golems.Hit hit = Golems.hit(e, true);
    if (hit == null || hit.golem().body() != GolemBody.IRON || hit.other() instanceof PlayerRef || getActiveLevel(hit.owner()) <= 0) {
      return;
    }
    fire(hit.owner(), hit.other(), hit.other().location(), false, e);
  }

  @Override
  public Outcome run(BlockUse use) {
    EntityDamageByEntityEvent e = context(EntityDamageByEntityEvent.class);
    LivingRef primary = use.target();
    if (e == null || primary == null || !(e.damager() instanceof MobRef golem)) {
      return Outcome.MISSED;
    }
    PlayerRef owner = use.player();
    AxeSunder sunder = PairAbility.owned(AxeSunder.ID, AxeSunder.class);
    int sunderLevel = Golems.level(sunder, owner);
    double shred = sunderLevel > 0 ? sunder.getShredPerStack(sunderLevel) : getConfig().shredPerStack;
    marks.apply(owner, primary, byLevel(getConfig().sunderCapByLevel, use.level()), shred, getConfig().toughnessShredRatio,
        getConfig().sunderTicks);
    LayerPort layers = LayerPort.current();
    layers.show(primary, LayerSpec.of(GolemancyDeclarations.LAYER_SUNDER).forTicks(Math.max(1, getConfig().sunderTicks)));
    AxeCleave cleave = PairAbility.owned(AxeCleave.ID, AxeCleave.class);
    int cleaveLevel = Golems.level(cleave, owner);
    if (cleaveLevel > 0 && e.damage() > 0D) {
      double share = byLevel(getConfig().coneShareByLevel, use.level());
      double damage = e.damage() * cleave.getDamageShare(cleaveLevel) * share;
      List<LivingRef> swept = cone(owner, golem, primary, cleave.getRadius(cleaveLevel) * share,
          cleave.getHalfArcDegrees(cleaveLevel), Math.max(1, (int) Math.round(cleave.getTargetCap(cleaveLevel) * share)));
      for (LivingRef target : swept) {
        AdaptApi.scheduler().runEntity(target, () -> {
          CLEAVING.set(true);
          try {
            target.damage(damage, golem);
          } finally {
            CLEAVING.set(false);
          }
        });
      }
      if (!swept.isEmpty() && layers.available()) {
        layers.show(golem, LayerSpec.of(GolemancyDeclarations.LAYER_SWEEP).forTicks(SWEEP_TICKS));
      } else if (!swept.isEmpty()) {
        fx(golem.location().add(golem.location().direction().multiply(1.5D)).add(0, 1.2D, 0), FxPriority.COMBAT, FxKind.AESTHETIC, owner)
            .burst(Particles.SWEEP_ATTACK, 2, 0.4D);
      }
    }
    return Outcome.INSTANT;
  }

  private List<LivingRef> cone(PlayerRef owner, MobRef golem, LivingRef primary, double radius, double halfArc, int cap) {
    List<LivingRef> swept = new ArrayList<>();
    if (radius <= 0D) {
      return swept;
    }
    Vec3 facing = flat(golem.location().direction()).normalize();
    double cosine = Math.cos(Math.toRadians(halfArc));
    for (EntityRef near : golem.nearbyEntities(radius, radius, radius)) {
      if (swept.size() >= cap) {
        break;
      }
      if (!(near instanceof LivingRef mob) || near instanceof PlayerRef || mob.uuid().equals(primary.uuid()) || mob.isDead()
          || mob.tameOwner() != null || Golems.of(mob).isPresent() || !canPVE(owner, mob)) {
        continue;
      }
      Vec3 toward = flat(mob.location().position().subtract(golem.location().position()));
      if (toward.length() <= radius && (toward.length() < 1.0E-3D || facing.dot(toward.normalize()) >= cosine)) {
        swept.add(mob);
      }
    }
    return swept;
  }

  private static Vec3 flat(Vec3 v) {
    return new Vec3(v.x(), 0D, v.z());
  }

  @ConfigDescription("Iron golem punches leave Sunder on what they hit and sweep through your Cleave cone.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Most Sunder stacks golem punches build on one target at levels 1, 2 and 3.", impact = "Higher values strip more armor.")
    int[] sunderCapByLevel = {2, 3, 4};
    @ConfigDoc(value = "Share of your Cleave cone's reach, targets and damage the golem uses at levels 1, 2 and 3.", impact = "Higher values sweep wider and harder.")
    double[] coneShareByLevel = {0.5D, 0.75D, 1D};
    @ConfigDoc(value = "Armor removed per Sunder stack when you have not learned Sunder; with Sunder your own value is used.", impact = "Higher values strip more armor per stack.")
    double shredPerStack = 1D;
    @ConfigDoc(value = "Share of the armor shred also taken from armor toughness.", impact = "Higher values also strip toughness.")
    double toughnessShredRatio = 0.5D;
    @ConfigDoc(value = "Ticks the golem's Sunder stacks last.", impact = "Higher values keep armor stripped longer.")
    int sunderTicks = 120;
  }
}
