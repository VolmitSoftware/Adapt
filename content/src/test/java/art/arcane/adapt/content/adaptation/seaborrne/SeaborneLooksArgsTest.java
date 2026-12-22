package art.arcane.adapt.content.adaptation.seaborrne;

import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.content.skill.SeaborneDeclarations;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.entity.BlockedDamage;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByBlockEvent;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.platform.world.WorldRef;
import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/** What the Brine Skin film and the Ink Veil cloud send their clients. */
class SeaborneLooksArgsTest {
  private final PlayerRef player = mock(PlayerRef.class);

  @Test
  void aBlowFromACreatureSendsItAsTheSource() {
    EntityRef zombie = mock(EntityRef.class);
    UUID id = UUID.randomUUID();
    when(zombie.uuid()).thenReturn(id);

    FxArgs args = SeaborneBrineSkin.filmArgs(new EntityDamageByEntityEvent(player, zombie, zombie, DamageCause.ENTITY_ATTACK,
        Id.minecraft("mob_attack"), 4D, false, FinalDamage.IDENTITY));

    assertThat(args).isNotNull();
    assertThat(args.entity("source", null)).isEqualTo(id);
  }

  @Test
  void aCactusSendsTheBlockCentreItPricksFrom() {
    BlockRef cactus = mock(BlockRef.class);
    Loc centre = new Loc(mock(WorldRef.class), 2.5D, 64.5D, 0.5D);
    when(cactus.center()).thenReturn(centre);

    FxArgs args = SeaborneBrineSkin.filmArgs(new EntityDamageByBlockEvent(player, cactus, DamageCause.CONTACT,
        Id.minecraft("cactus"), 1D, FinalDamage.IDENTITY, BlockedDamage.NONE));

    assertThat(args).isNotNull();
    assertThat(args.vector("from", null)).isEqualTo(new Vec3(2.5D, 64.5D, 0.5D));
  }

  @Test
  void aFallIsFlaggedAndDrowningShowsNoFilm() {
    FxArgs fall = SeaborneBrineSkin.filmArgs(new EntityDamageEvent(player, DamageCause.FALL, Id.minecraft("fall"), 3D,
        FinalDamage.IDENTITY));

    assertThat(fall).isNotNull();
    assertThat(fall.flag("fall")).isTrue();
    assertThat(SeaborneBrineSkin.filmArgs(new EntityDamageEvent(player, DamageCause.DROWNING, Id.minecraft("drown"), 1D,
        FinalDamage.IDENTITY))).isNull();
  }

  @Test
  void theInkVeilFieldDrawsTheInkCloudForItsRadiusAndTicks() {
    FxArgs args = SeaborneInkVeil.inkCloud(3.5D, 80);

    assertThat(args.id("look", null)).isEqualTo(SeaborneDeclarations.Cues.INK_CLOUD);
    assertThat(args.number("radius", 0D)).isEqualTo(3.5D);
    assertThat(args.integer("ticks", 0)).isEqualTo(80);
  }
}
