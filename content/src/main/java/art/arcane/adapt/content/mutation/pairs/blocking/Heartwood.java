package art.arcane.adapt.content.mutation.pairs.blocking;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.viewer.LayerSpec;
import art.arcane.adapt.content.adaptation.blocking.GuardFx;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.PairAbsorption;
import art.arcane.adapt.content.skill.BlockingDeclarations;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.value.Id;
import org.jetbrains.annotations.Nullable;

import java.util.Map;
import java.util.UUID;

/**
 * Blocking leading Axes, third ability: with an axe in hand, hits the raised shield blocks grow bark. Lowering the
 * shield turns the bark into absorption hearts for a few seconds; unspent bark fades after the last block.
 */
public final class Heartwood extends ShieldAbility<Heartwood.Config> {
  private final Map<UUID, Bark> bark = playerState();
  private final Map<UUID, Long> grants = playerState();

  public Heartwood(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("oak_log"), Hook.BLOCK, Hook.PARRY);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().hitsPerStackByLevel, level), 0), 1);
    statLore(v, Format.f(byLevel(getConfig().maxStacksByLevel, level), 0), 2);
    statLore(v, Format.f(getConfig().absorptionPerStack, 0), 3);
  }

  @Override
  protected void onBlocked(PlayerRef defender, @Nullable LivingRef attacker, EntityDamageByEntityEvent hit) {
    grow(defender, attacker);
  }

  @Override
  protected void onParry(PlayerRef defender, @Nullable LivingRef attacker, EntityDamageByEntityEvent hit) {
    grow(defender, attacker);
  }

  private void grow(PlayerRef p, @Nullable LivingRef attacker) {
    if (attacker == null || Mutations.farmed(p, attacker) || !ItemKinds.isAxe(p.inventory().mainHand())) {
      return;
    }
    int level = getActiveLevel(p);
    if (level <= 0 || !usable()) {
      return;
    }
    Config c = getConfig();
    long now = System.currentTimeMillis();
    Bark held = live(p, now);
    int max = byLevel(c.maxStacksByLevel, level);
    int hits = held.hits + 1;
    int stacks = held.stacks;
    if (hits >= byLevel(c.hitsPerStackByLevel, level)) {
      hits = 0;
      stacks = Math.min(max, stacks + 1);
    }
    bark.put(p.uuid(), new Bark(stacks, hits, now));
    if (stacks > held.stacks) {
      GuardFx.layer(p, LayerSpec.of(BlockingDeclarations.LAYER_BARK).value(stacks).forTicks((int) (c.fadeMillis / 50L)));
      GuardFx.cue(this, p, BlockingDeclarations.CUE_HEARTWOOD_BARK, FxArgs.builder().integer("stacks", stacks)
              .integer("max", max).vector("direction", p.location().direction()).build(),
          FxPriority.COMBAT, FxKind.AESTHETIC, p, (FxEmitter fx) -> fx
              .particle(GuardFx.crack(Id.minecraft("oak_log")), 3, 0D, 1D, 0D, 0.3D, 0.01D)
              .sound(Sounds.BLOCK_WOOD_PLACE, 0.4F, 0.8F));
    }
  }

  /** The player's bark, or none once the fade has passed since their last block. */
  private Bark live(PlayerRef p, long now) {
    Bark held = bark.get(p.uuid());
    if (held == null) {
      return Bark.NONE;
    }
    if (now - held.lastBlock > getConfig().fadeMillis) {
      bark.remove(p.uuid(), held);
      GuardFx.hide(p, BlockingDeclarations.LAYER_BARK);
      return Bark.NONE;
    }
    return held;
  }

  @Override
  protected void onLowered(PlayerRef defender) {
    Bark held = live(defender, System.currentTimeMillis());
    if (held.stacks > 0) {
      fire(defender, null, defender.location(), false);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef p = use.player();
    Bark held = bark.remove(p.uuid());
    GuardFx.hide(p, BlockingDeclarations.LAYER_BARK);
    if (held == null || held.stacks <= 0) {
      return Outcome.MISSED;
    }
    Config c = getConfig();
    double granted = held.stacks * c.absorptionPerStack;
    PairAbsorption.set(this, p, Math.max(p.absorption(), granted));
    Long token = System.nanoTime();
    grants.put(p.uuid(), token);
    AdaptApi.scheduler().runEntity(p, () -> expire(p, token, granted), c.durationTicks);
    GuardFx.cue(this, p, BlockingDeclarations.CUE_HEARTWOOD_HARDEN, FxArgs.builder().integer("stacks", held.stacks)
            .vector("direction", p.location().direction()).build(),
        FxPriority.COMBAT, FxKind.AESTHETIC, p, (FxEmitter fx) -> fx
            .particle(Particles.COMPOSTER, 10, 0D, 1D, 0D, 0.4D, 0.02D)
            .dustBurst(SkillMaterial.AXES_AMBER, 6, 0.4D, 0.8F)
            .sound(Sounds.BLOCK_WOOD_BREAK, 0.7F, 0.9F));
    return Outcome.QUIET;
  }

  /** Takes the hearts back when no later grant replaced them and they are still unspent. */
  private void expire(PlayerRef p, Long token, double granted) {
    if (grants.remove(p.uuid(), token) && p.isValid() && p.absorption() <= granted + 1.0E-6D) {
      p.setAbsorption(0D);
    }
  }

  private record Bark(int stacks, int hits, long lastBlock) {
    static final Bark NONE = new Bark(0, 0, 0L);
  }

  @ConfigDescription("With an axe in hand, hits your shield blocks grow bark. Lowering the shield turns the bark into absorption hearts for a few seconds.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Blocked hits per bark stack at levels 1, 2 and 3.", impact = "Lower values grow bark faster.")
    int[] hitsPerStackByLevel = {2, 2, 1};
    @ConfigDoc(value = "Most bark stacks held at levels 1, 2 and 3.", impact = "Higher values pay back more absorption.")
    int[] maxStacksByLevel = {4, 6, 8};
    @ConfigDoc(value = "Absorption points each stack turns into; 2 is one heart.", impact = "Higher values give a bigger buffer per stack.")
    double absorptionPerStack = 2D;
    @ConfigDoc(value = "Ticks the absorption lasts.", impact = "Higher values keep the hearts longer.")
    int durationTicks = 200;
    @ConfigDoc(value = "Milliseconds after your last block that unspent bark fades.", impact = "Higher values let bark wait longer for the lowered shield.")
    long fadeMillis = 8000L;
  }
}
