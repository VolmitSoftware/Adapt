package art.arcane.adapt.engine.addon;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.addon.AdaptAddon;
import art.arcane.adapt.api.addon.AddonHandle;
import art.arcane.adapt.api.addon.AddonState;
import art.arcane.adapt.api.addon.ContentRegistrar;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.content.AdaptationConfig;
import art.arcane.adapt.api.content.SimpleAdaptation;
import art.arcane.adapt.api.content.SimpleSkill;
import art.arcane.adapt.api.content.SkillConfig;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.mutation.Signature;
import art.arcane.adapt.api.mutation.SkillPair;
import art.arcane.adapt.api.text.MessageBundle;
import art.arcane.adapt.content.skill.SkillSwords;
import art.arcane.adapt.platform.event.CancellableEvent;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.testkit.TestAdapt;
import art.arcane.adapt.testkit.TestKits;
import art.arcane.adapt.testkit.TestPlatform;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * An addon whose skill, adaptation and signature declare {@code @Handle(ignoreCancelled = false)}, a flag component
 * handlers do not read: each of them is left out with a warning naming the method and the fix, while the addon's
 * other content and Adapt's own skills load and handle events.
 */
class CancelledFlagAddonTest {
  static final Id SWORDS = Id.adapt("swords");
  static final Id SOUND = Id.of("careless", "sound");
  static final Id BROKEN = Id.of("careless", "broken");
  static final Id STEADY = Id.of("careless", "sound/steady");
  static final Id FLAGGED = Id.of("careless", "sound/flagged");
  static final MutationSlot FLAGGED_SLOT = new MutationSlot(new SkillPair(SWORDS, SOUND), AbilitySlot.FIRST);
  static final MutationSlot STEADY_SLOT = new MutationSlot(new SkillPair(SWORDS, SOUND), AbilitySlot.SECOND);

  @TempDir
  Path data;

  private TestAdapt adapt;
  private TestPlatform platform;

  @AfterEach
  void stop() {
    if (adapt != null) {
      adapt.close();
      assertThat(adapt.handlerFailures()).isEmpty();
    }
  }

  @Test
  void eachFlaggedComponentIsLeftOutAndNamedWhileTheRestLoadsAndHandlesEvents() {
    platform = TestPlatform.builder(data).build();
    adapt = TestAdapt.start(platform, List.of(SkillSwords.class));

    AddonHandle handle = AdaptApi.addons().install(new Careless());

    assertThat(handle.state()).isEqualTo(AddonState.ACTIVE);
    assertThat(AdaptApi.content().skill(SWORDS)).isPresent();
    assertThat(adapt.core().getAdaptServer().getSkillRegistry().getSkill(BROKEN)).isNull();
    assertThat(AdaptApi.content().skill(BROKEN).orElseThrow().isRuntimeRegistered()).isFalse();
    assertThat(AdaptApi.content().skill(SOUND).orElseThrow().getAdaptations())
        .extracting(Adaptation::getId).containsExactly(STEADY);
    assertThat(AdaptApi.content().mutated(FLAGGED_SLOT)).isEmpty();
    assertThat(AdaptApi.content().mutated(STEADY_SLOT)).get().isInstanceOf(SteadySignature.class);
    assertThat(platform.log().warnings())
        .anyMatch(line -> line.contains(FlaggedSkill.class.getName() + "#settle(Ping)")
            && line.contains("@ReceiveCancelledEvents"))
        .anyMatch(line -> line.contains(FlaggedAdaptation.class.getName() + "#settle(Ping)")
            && line.contains("@ReceiveCancelledEvents"))
        .anyMatch(line -> line.contains(FlaggedSignature.class.getName() + "#settle(Ping)")
            && line.contains("@ReceiveCancelledEvents"));

    adapt.post(new Ping());

    Steady steady = (Steady) AdaptApi.content().adaptation(STEADY).orElseThrow();
    assertThat(steady.seen.get()).isEqualTo(1);
  }

  static final class Careless implements AdaptAddon {
    @Override
    public String namespace() {
      return "careless";
    }

    @Override
    public void register(ContentRegistrar registrar) {
      registrar.messages(MessageBundle.builder()
          .message("skill.sound.name", "Sound")
          .message("skill.sound.description", "Loads.")
          .message("skill.broken.name", "Broken")
          .message("skill.broken.description", "Left out.")
          .message("adaptation.sound.steady.name", "Steady")
          .message("adaptation.sound.steady.description", "Loads.")
          .message("adaptation.sound.flagged.name", "Flagged")
          .message("adaptation.sound.flagged.description", "Left out.")
          .message("pair.adapt.swords.careless.sound.first.name", "Flagged Echo")
          .message("pair.adapt.swords.careless.sound.first.description", "Left out.")
          .message("pair.adapt.swords.careless.sound.second.name", "Steady Echo")
          .message("pair.adapt.swords.careless.sound.second.description", "Loads.")
          .build());
      registrar.skill(SOUND, SoundSkill::new);
      registrar.skill(BROKEN, FlaggedSkill::new);
      registrar.signature(SWORDS, SOUND, AbilitySlot.FIRST, FlaggedSignature::new);
      registrar.signature(SWORDS, SOUND, AbilitySlot.SECOND, SteadySignature::new);
    }
  }

  public static final class Ping extends CancellableEvent {
  }

  public static final class SoundSkill extends SimpleSkill<SoundSkill.Config> {
    public SoundSkill() {
      super(SOUND);
      registerConfiguration(Config.class);
      setColor(Rgb.of(0x3B6D8A));
      setIcon(Id.minecraft("note_block"));
      registerAdaptation(STEADY, Steady::new);
      registerAdaptation(FLAGGED, FlaggedAdaptation::new);
      registerMutationKit(TestKits.open(SOUND));
    }

    public static final class Config extends SkillConfig {
    }
  }

  public static final class FlaggedSkill extends SimpleSkill<FlaggedSkill.Config> {
    public FlaggedSkill() {
      super(BROKEN);
      registerConfiguration(Config.class);
      setColor(Rgb.of(0x8A3B3B));
      setIcon(Id.minecraft("barrier"));
    }

    @Handle(priority = EventPriority.MONITOR, ignoreCancelled = false)
    public void settle(Ping event) {
    }

    public static final class Config extends SkillConfig {
    }
  }

  public static final class Steady extends SimpleAdaptation<AdaptationConfig> {
    final AtomicInteger seen = new AtomicInteger();

    public Steady() {
      super(STEADY);
      registerConfiguration(AdaptationConfig.class);
    }

    @Handle
    public void on(Ping event) {
      seen.incrementAndGet();
    }

    @Override
    public void addStats(int level, StatLines lines) {
    }
  }

  public static final class FlaggedAdaptation extends SimpleAdaptation<AdaptationConfig> {
    public FlaggedAdaptation() {
      super(FLAGGED);
      registerConfiguration(AdaptationConfig.class);
    }

    @Handle(priority = EventPriority.MONITOR, ignoreCancelled = false)
    public void settle(Ping event) {
    }

    @Override
    public void addStats(int level, StatLines lines) {
    }
  }

  public static final class FlaggedSignature extends Signature<Signature.Config> {
    public FlaggedSignature(MutationSlot slot) {
      super(slot);
      registerConfiguration(Signature.Config.class);
    }

    @Handle(priority = EventPriority.MONITOR, ignoreCancelled = false)
    public void settle(Ping event) {
    }

    @Override
    public Outcome run(BlockUse use) {
      return Outcome.INSTANT;
    }

    @Override
    public long cooldownMillis(int level) {
      return 0L;
    }
  }

  public static final class SteadySignature extends Signature<Signature.Config> {
    public SteadySignature(MutationSlot slot) {
      super(slot);
      registerConfiguration(Signature.Config.class);
    }

    @Override
    public Outcome run(BlockUse use) {
      return Outcome.INSTANT;
    }

    @Override
    public long cooldownMillis(int level) {
      return 0L;
    }
  }
}
