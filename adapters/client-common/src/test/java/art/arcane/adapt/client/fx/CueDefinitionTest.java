package art.arcane.adapt.client.fx;

import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxShape;
import art.arcane.adapt.platform.fx.ParticleData;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.value.Vec3;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CueDefinitionTest {
    private static final String JSON = """
            {"lifetime": 10, "steps": [
              {"at": 0, "shape": {"type": "ring", "particle": "minecraft:dust", "radius": "$radius|1.5", "points": 12, "color": "$tint"}},
              {"at": 2, "every": 4, "until": 9, "sound": {"id": "minecraft:block.anvil.land", "pitch": "$pitch|1.2"}}
            ]}
            """;

    private static final class Recorder implements CueDefinition.Output {
        private final List<FxShape> shapes = new ArrayList<>();
        private final List<Integer> soundTicks = new ArrayList<>();
        private final List<Float> pitches = new ArrayList<>();
        private int tick;

        @Override
        public void shape(FxShape shape, Vec3 at, Id skill) {
            shapes.add(shape);
        }

        @Override
        public void sound(Id sound, Vec3 at, float volume, float pitch) {
            soundTicks.add(tick);
            pitches.add(pitch);
        }
    }

    @Test
    void stepsRunAtTheirTicksWithArgumentsAndDefaults() {
        CueDefinition cue = CueDefinition.parse(JSON);
        FxArgs args = FxArgs.builder().number("radius", 3.0D).color("tint", new Rgb(255, 0, 0)).build();
        Recorder recorder = new Recorder();
        boolean alive = true;
        for (int age = 0; alive; age++) {
            recorder.tick = age;
            alive = cue.run(age, false, new Vec3(0, 0, 0), args, null, recorder);
        }

        assertEquals(1, recorder.shapes.size());
        FxShape.Ring ring = assertInstanceOf(FxShape.Ring.class, recorder.shapes.get(0));
        assertEquals(3.0D, ring.radius());
        assertEquals(new ParticleData.Dust(new Rgb(255, 0, 0), 1.0F), ring.particle().data());
        assertEquals(List.of(2, 6), recorder.soundTicks);
        assertEquals(1.2F, recorder.pitches.get(0), 1.0E-6F);
    }

    @Test
    void attachedCuesOutliveTheirLifetime() {
        CueDefinition cue = CueDefinition.parse(JSON);

        assertFalse(cue.run(9, false, new Vec3(0, 0, 0), FxArgs.EMPTY, null, new Recorder()));
        assertTrue(cue.run(9, true, new Vec3(0, 0, 0), FxArgs.EMPTY, null, new Recorder()));
    }

    @Test
    void paletteFilesMapVanillaParticles() {
        Palette.Sheet sheet = Palette.parse("{\"particles\": {\"minecraft:crit\": \"adapt:knuckle_spark\", \"bad id!\": \"x\"}}");

        assertEquals(Map.of(Id.minecraft("crit"), new Palette.Swap(Id.adapt("knuckle_spark"), null)), sheet.swaps());
        assertEquals(Map.of(Id.minecraft("crit"), new Palette.Swap(Id.adapt("chi"), null)),
                Palette.parse("{\"minecraft:crit\": \"adapt:chi\"}").swaps());
        assertEquals(Map.of(Id.minecraft("crit"), new Palette.Swap(Id.adapt("default/crit"), null)), Palette.parse(
                "{\"swaps\": [{\"vanilla\": \"minecraft:crit\", \"particle\": \"adapt:default/crit\"}]}").swaps());
    }

    @Test
    void paletteFilesCarrySkillColorAndSwapTints() {
        Palette.Sheet sheet = Palette.parse("{\"color\": \"#42ADAA\", \"swaps\": [{\"vanilla\": \"minecraft:enchant\", "
                + "\"particle\": \"adapt:clock_tick\", \"tint\": \"#E2C478\"}, {\"vanilla\": \"minecraft:flash\", "
                + "\"particle\": \"adapt:chrono_ring\", \"tint\": \"bad\"}]}");

        assertEquals(Rgb.of(0x42ADAA), sheet.color());
        assertEquals(new Palette.Swap(Id.adapt("clock_tick"), Rgb.of(0xE2C478)), sheet.swaps().get(Id.minecraft("enchant")));
        assertEquals(new Palette.Swap(Id.adapt("chrono_ring"), null), sheet.swaps().get(Id.minecraft("flash")));
    }
}
