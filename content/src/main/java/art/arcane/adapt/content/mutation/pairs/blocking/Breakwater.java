package art.arcane.adapt.content.mutation.pairs.blocking;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.viewer.LayerSpec;
import art.arcane.adapt.content.adaptation.blocking.BlockingMirror;
import art.arcane.adapt.content.adaptation.blocking.BlockingMirrorBlock;
import art.arcane.adapt.content.adaptation.blocking.BlockingShields;
import art.arcane.adapt.content.adaptation.blocking.GuardFx;
import art.arcane.adapt.content.adaptation.seaborrne.SeaborneStormStrike;
import art.arcane.adapt.content.adaptation.seaborrne.SeaborneWet;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.PairAbsorption;
import art.arcane.adapt.content.mutation.pairs.seaborne.SeaborneKit;
import art.arcane.adapt.content.skill.BlockingDeclarations;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.value.Id;
import org.jetbrains.annotations.Nullable;

import java.util.Map;
import java.util.UUID;

/**
 * Blocking leading Seaborne, first ability: while you are wet, hits your raised shield blocks build a tidal ward of
 * absorption and call Storm Strike's lightning on the attacker on a cadence, and tridents it stops fly back.
 */
public final class Breakwater extends ShieldAbility<Breakwater.Config> {
  private static final Id TRIDENT = Id.minecraft("trident");
  private final BlockingMirror mirror = new BlockingMirror(this, "breakwater-damage-factor",
      (PlayerRef defender, BlockingMirror.Reflection reflection) -> BlockingMirrorBlock.mirrorFlash(this, defender));
  private final Map<UUID, Integer> blocks = playerState();

  public Breakwater(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("nautilus_shell"), Hook.BLOCK);
  }

  @Override
  protected void onRuntimeActivated() {
    mirror.activate();
  }

  @Override
  public void unregister() {
    mirror.close();
    super.unregister();
  }

  @Override
  public boolean paysOut() {
    return true;
  }

  @Override
  public boolean quietVoice() {
    return true;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().capByLevel, level), 0), 1);
    statLore(v, byLevel(getConfig().strikeEveryByLevel, level), 2);
  }

  @Handle(priority = EventPriority.HIGHEST)
  public void trident(EntityDamageByEntityEvent e) {
    if (e.damager() instanceof ProjectileRef shot) {
      mirror.applyReflectedDamage(e, shot);
    }
    if (e.damager() instanceof ProjectileRef shot && TRIDENT.equals(shot.type()) && !BlockingMirror.reflected(shot)
        && e.entity() instanceof PlayerRef p && BlockingShields.blocker(this, e) != null && SeaborneWet.isWet(p)
        && getActiveLevel(p) > 0 && mirror.accepting()
        && mirror.reflect(p, shot, new BlockingMirror.Shot(1D, 1D, 0L, 0.08D, 1.5D))) {
      e.setCancelled(true);
    }
  }

  @Override
  protected void onBlocked(PlayerRef defender, @Nullable LivingRef attacker, EntityDamageByEntityEvent hit) {
    if (attacker != null && SeaborneWet.isWet(defender)) {
      fire(defender, attacker, null, Mutations.farmed(defender, attacker));
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef p = use.player();
    LivingRef attacker = use.target();
    Config c = getConfig();
    int level = use.level();
    double cap = byLevel(c.capByLevel, level);
    double now = p.absorption();
    if (now < cap) {
      PairAbsorption.set(this, p, Math.min(cap, now + c.wardPerBlock));
    }
    GuardFx.layer(p, LayerSpec.of(BlockingDeclarations.LAYER_WATER_FILM).value((int) Math.round(p.absorption() * 10D)));
    boolean struck = false;
    int every = Math.max(1, attacker instanceof PlayerRef ? Math.max(byLevel(c.strikeEveryByLevel, level), c.playerStrikeEvery)
        : byLevel(c.strikeEveryByLevel, level));
    int count = blocks.merge(p.uuid(), 1, Integer::sum);
    SeaborneStormStrike storm = SeaborneKit.storm();
    if (attacker != null && count >= every) {
      blocks.remove(p.uuid());
      struck = storm != null && storm.strike(p, attacker, 1D, SeaborneStormStrike.Flags.NONE);
    }
    boolean thunder = struck;
    cue(p.location().add(0, 1D, 0), new FxCue(BlockingDeclarations.CUE_BREAKWATER, FxArgs.builder()
            .vector("direction", p.location().direction()).flag("strike", thunder).build()),
        FxPriority.COMBAT, FxKind.AESTHETIC, p, (FxEmitter fallback) -> {
          fallback.particle(Particles.BUBBLE, 8, 0, 0.3D, 0.5D, 0.3D, 0.05D);
          fallback.sound(thunder ? Sounds.ENTITY_LIGHTNING_BOLT_THUNDER : Sounds.ENTITY_PLAYER_SPLASH, thunder ? 0.35F : 0.4F, thunder ? 1.6F : 1.3F);
        });
    return Outcome.QUIET;
  }

  @ConfigDescription("While wet, blocked hits build a tidal ward and call lightning on the attacker, and blocked tridents fly back.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Absorption each blocked hit adds while wet.", impact = "Higher values ward faster.")
    double wardPerBlock = 1D;
    @ConfigDoc(value = "Most absorption the ward builds to at levels 1, 2 and 3; it refills while you are wet.", impact = "Higher values let the ward grow larger.")
    double[] capByLevel = {6D, 10D, 14D};
    @ConfigDoc(value = "Blocked hits between lightning strikes on the attacker at levels 1, 2 and 3.", impact = "Lower values call lightning more often.")
    int[] strikeEveryByLevel = {3, 2, 1};
    @ConfigDoc(value = "Fewest blocked hits between strikes when the attacker is a player.", impact = "Higher values strike players less often.")
    int playerStrikeEvery = 3;
  }
}
