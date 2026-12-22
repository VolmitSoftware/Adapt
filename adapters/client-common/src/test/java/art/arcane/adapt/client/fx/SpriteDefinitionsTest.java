package art.arcane.adapt.client.fx;

import art.arcane.adapt.platform.value.Id;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class SpriteDefinitionsTest {
    private static final JsonObject SETS = JsonParser.parseString("{\"puff\": {\"first\": 0, \"count\": 4}}").getAsJsonObject();
    private static final Id SAMPLE = Id.adapt("sample");

    @Test
    void theProtectedChronosAfterimageKeepsTheSizeItWasDrawnAt() {
        SpriteDefinitions.Definition ghost = SpriteDefinitions.parse(Id.adapt("afterimage"), JsonParser.parseString(
                "{\"sprite\": \"puff\", \"motion\": \"drift\", \"size\": [0.5, 0.3]}").getAsJsonObject(), SETS);

        assertEquals(0.5F, ghost.sizeStart(), 1.0E-6F);
        assertEquals(0.3F, ghost.sizeEnd(), 1.0E-6F);
        assertEquals(0.5F, ghost.cap(), 1.0E-6F);
        assertEquals(0.5F, SpriteDefinitions.cap(Id.adapt("afterimage"), "drift"), 1.0E-6F);
    }

    @Test
    void aSpriteNeverGrowsPastTheSizeCap() {
        SpriteDefinitions.Definition smoke = SpriteDefinitions.parse(SAMPLE, JsonParser.parseString(
                "{\"sprite\": \"puff\", \"motion\": \"rise\", \"size\": [0.6, 1.2]}").getAsJsonObject(), SETS);

        assertEquals(SpriteDefinitions.MAX_SIZE, smoke.sizeStart(), 1.0E-6F);
        assertEquals(SpriteDefinitions.MAX_SIZE, smoke.sizeEnd(), 1.0E-6F);
    }

    @Test
    void spritesStayNearVanillaParticleSize() {
        assertEquals(0.2F, SpriteDefinitions.MAX_SIZE, 1.0E-6F);
        assertEquals(0.3F, SpriteDefinitions.MAX_DECAL_SIZE, 1.0E-6F);
        assertEquals(SpriteDefinitions.MAX_SIZE, SpriteDefinitions.cap("rise"), 1.0E-6F);
        assertEquals(SpriteDefinitions.MAX_DECAL_SIZE, SpriteDefinitions.cap("decal"), 1.0E-6F);
        assertEquals(SpriteDefinitions.MAX_DECAL_SIZE, SpriteDefinitions.cap("flat"), 1.0E-6F);
    }

    @Test
    void aDecalStopsAtTheDecalCap() {
        SpriteDefinitions.Definition ring = SpriteDefinitions.parse(SAMPLE, JsonParser.parseString(
                "{\"sprite\": \"puff\", \"motion\": \"decal\", \"size\": [0.25, 2.0]}").getAsJsonObject(), SETS);

        assertEquals(0.25F, ring.sizeStart(), 1.0E-6F);
        assertEquals(SpriteDefinitions.MAX_DECAL_SIZE, ring.sizeEnd(), 1.0E-6F);
    }

    @Test
    void aLaidSpriteMayReachTheDecalCap() {
        SpriteDefinitions.Definition streak = SpriteDefinitions.parse(SAMPLE, JsonParser.parseString(
                "{\"sprite\": \"puff\", \"motion\": \"streak\", \"size\": [0.28, 2.0]}").getAsJsonObject(), SETS);

        assertEquals(0.28F, streak.sizeStart(), 1.0E-6F);
        assertEquals(SpriteDefinitions.MAX_DECAL_SIZE, streak.sizeEnd(), 1.0E-6F);
    }

    @Test
    void aLaidSpriteFadesInAndOutSoOverlappingOnesHoldSteady() {
        assertEquals(0.0F, SpriteDefinitions.fade(0.0F), 1.0E-6F);
        assertEquals(1.0F, SpriteDefinitions.fade(0.25F), 1.0E-6F);
        assertEquals(1.0F, SpriteDefinitions.fade(0.6F), 1.0E-6F);
        assertEquals(0.0F, SpriteDefinitions.fade(1.0F), 1.0E-6F);
        for (float progress = 0.0F; progress <= 0.25F; progress += 0.05F) {
            assertEquals(1.0F, SpriteDefinitions.fade(progress) + SpriteDefinitions.fade(progress + 0.75F), 1.0E-5F);
        }
    }
}
