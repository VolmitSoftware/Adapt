package art.arcane.adapt.content.mutation.pairs.blocking;

import art.arcane.adapt.api.AdaptApi;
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
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.player.PlayerProfile;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.blocking.GuardFx;
import art.arcane.adapt.content.adaptation.discovery.SpeciesNotes;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.BlockingDeclarations;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.value.Id;
import org.jetbrains.annotations.Nullable;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Blocking leading Discovery, second ability: each parry teaches you about the species that swung, banking Field
 * Notes progress for it as kills would, up to a daily cap per species.
 */
public final class StudiedParry extends ShieldAbility<StudiedParry.Config> {
  private static final Id PAGE = Id.minecraft("paper");
  private static final long DAY_MILLIS = 86_400_000L;
  private final Map<UUID, Map<Id, int[]>> daily = playerState();

  public StudiedParry(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("book"), Hook.PARRY);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().killsPerParryByLevel, level), 0), 1);
    statLore(v, Format.f(getConfig().dailyCap, 0), 2);
  }

  @Override
  protected void onParry(PlayerRef defender, @Nullable LivingRef attacker, EntityDamageByEntityEvent hit) {
    if (attacker != null && !(attacker instanceof PlayerRef)) {
      fire(defender, attacker, null, Mutations.farmed(defender, attacker));
    }
  }

  @Override
  public boolean paysOut() {
    return true;
  }

  @Override
  public Outcome run(BlockUse use) {
    LivingRef attacker = use.target();
    PlayerProfile profile = getPlayer(use.player());
    if (attacker == null || profile == null) {
      return Outcome.MISSED;
    }
    int day = (int) (System.currentTimeMillis() / DAY_MILLIS);
    int[] counted = daily.computeIfAbsent(use.player().uuid(), (UUID id) -> new ConcurrentHashMap<>())
        .compute(attacker.type(), (Id species, int[] held) -> held == null || held[0] != day ? new int[]{day, 0} : held);
    int kills = Math.min(byLevel(getConfig().killsPerParryByLevel, use.level()), getConfig().dailyCap - counted[1]);
    if (kills <= 0) {
      return Outcome.MISSED;
    }
    counted[1] += kills;
    SpeciesNotes.record(profile, attacker.type(), kills * getConfig().bankPerKill, getConfig().fieldNotesCap);
    GuardFx.flyIn(AdaptApi.platform().host().items().create(PAGE, 1), attacker.eyeLocation(), use.player());
    cue(attacker.location().add(0, attacker.height() + 0.3D, 0), new FxCue(BlockingDeclarations.CUE_STUDY_GLYPH, FxArgs.EMPTY), FxPriority.AMBIENT, FxKind.AESTHETIC, use.player(), (FxEmitter fallback) -> fallback
        .particle(Particles.ENCHANT, 8, 0, 0.3D, 0.2D, 0.3D, 0.3D));
    return Outcome.INSTANT;
  }

  @ConfigDescription("Each parry banks Field Notes progress for the species that swung, up to a daily cap.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Kills counted per parry at levels 1, 2 and 3.", impact = "Higher values study species faster.")
    int[] killsPerParryByLevel = {1, 2, 3};
    @ConfigDoc(value = "Most kills a day parries count per species.", impact = "Higher values let parries study more.")
    int dailyCap = 20;
    @ConfigDoc(value = "Field Notes bank per kill, Field Notes' own rate.", impact = "Higher values bank faster.")
    double bankPerKill = 0.15D;
    @ConfigDoc(value = "Most a species bank grows from parries, Field Notes' cap at its middle level.", impact = "Higher values let parries bank more.")
    double fieldNotesCap = 1.75D;
  }
}
