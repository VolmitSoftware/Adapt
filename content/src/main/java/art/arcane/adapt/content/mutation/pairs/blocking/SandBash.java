package art.arcane.adapt.content.mutation.pairs.blocking;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.field.FieldPort;
import art.arcane.adapt.api.field.FieldSpec;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.blocking.BlockingBulwarkBash;
import art.arcane.adapt.content.adaptation.blocking.GuardFx;
import art.arcane.adapt.content.adaptation.stealth.StealthFx;
import art.arcane.adapt.content.declare.AdaptIds;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.BlockingDeclarations;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.value.BlockFace;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.world.BlockRef;

import java.util.Set;

import org.jetbrains.annotations.Nullable;

/** Blocking leading Excavation, second ability: a Bulwark Bash onto sand or gravel throws up a blinding cloud. */
public final class SandBash extends ShieldAbility<SandBash.Config> {
  private static final Id BLINDNESS = Id.minecraft("blindness");
  private static final Set<Id> LOOSE = Set.of(Id.minecraft("sand"), Id.minecraft("red_sand"), Id.minecraft("gravel"),
      Id.minecraft("suspicious_sand"), Id.minecraft("suspicious_gravel"));

  public SandBash(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("sand"), Hook.BASH);
    requires(BlockingBulwarkBash.ID);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.duration(byLevel(getConfig().blindTicksByLevel, level) * 50D, 0), 1);
  }

  @Override
  protected void onBash(PlayerRef striker, LivingRef target, EntityDamageByEntityEvent hit) {
    if (ground(target) != null) {
      fire(striker, target, null, false);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    LivingRef target = use.target();
    BlockRef ground = target == null ? null : ground(target);
    if (target == null || ground == null) {
      return Outcome.MISSED;
    }
    int ticks = byLevel(getConfig().blindTicksByLevel, use.level());
    double radius = getConfig().cloudRadius;
    int blinded = 0;
    for (EntityRef near : target.nearbyEntities(radius, radius, radius)) {
      if (blinded >= getConfig().maxBlinded) {
        break;
      }
      if (near instanceof LivingRef struck && !struck.uuid().equals(use.player().uuid()) && canDamageTarget(use.player(), struck)) {
        AdaptApi.scheduler().runEntity(struck, () -> struck.addEffect(EffectInstance.of(BLINDNESS, ticks, 0)));
        blinded++;
      }
    }
    target.addEffect(EffectInstance.of(BLINDNESS, ticks, 0));
    FieldPort fields = FieldPort.current();
    if (fields.available()) {
      if (fields.open(target.location(), FieldSpec.builder(AdaptIds.EntityStyles.SMOKE, radius).shape(FieldSpec.Shape.SPHERE, radius)
          .lifetimeTicks(ticks).owner(use.player()).blocksSight()
          .args(FxArgs.builder().id("block", ground.type()).number("alpha", 0D).build()).build()).isPresent()) {
        StealthFx.smokeScreen(this, target.location().add(0D, 0.5D, 0D), radius, ticks,
            FxArgs.builder().id("block", ground.type()).build(), use.player());
      }
      GuardFx.shock(target.location(), radius, 0.4D, use.player());
    }
    cue(target.location().add(0, 0.5D, 0), new FxCue(BlockingDeclarations.CUE_SAND_BURST, FxArgs.builder().id("block", ground.type()).number("radius", radius).build()), FxPriority.COMBAT, FxKind.AESTHETIC, use.player(), (FxEmitter fallback) -> fallback
        .particle(Particles.blockCrack(ground.state()), 30, 0, radius * 0.4D, 0.6D, radius * 0.4D, 0.05D)
        .sound(Sounds.BLOCK_SAND_BREAK, 1F, 0.8F));
    return Outcome.lasting(target, ticks);
  }

  private static @Nullable BlockRef ground(LivingRef target) {
    BlockRef feet = target.world().blockAt(target.location());
    if (LOOSE.contains(feet.type())) {
      return feet;
    }
    BlockRef below = feet.relative(BlockFace.DOWN);
    return LOOSE.contains(below.type()) ? below : null;
  }

  @ConfigDescription("A Bulwark Bash onto sand or gravel throws up a cloud that blinds the creatures it struck.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Ticks of blindness at levels 1, 2 and 3.", impact = "Higher values blind longer.")
    int[] blindTicksByLevel = {20, 40, 60};
    @ConfigDoc(value = "Blocks around the target the cloud reaches; the bash shockwave strikes about this far.", impact = "Higher values blind more of the crowd.")
    double cloudRadius = 3D;
    @ConfigDoc(value = "Most creatures besides the target one cloud blinds.", impact = "Lower values cap work in large crowds.")
    int maxBlinded = 12;
  }
}
