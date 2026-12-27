package app.taptranslate

import android.graphics.Rect
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class GeminiTest {
    private fun response(answer: String) = JSONObject().put("status", "completed").put("steps", JSONArray()
        .put(JSONObject().put("type", "thought").put("signature", "x"))
        .put(JSONObject().put("type", "model_output").put("content",
            JSONArray().put(JSONObject().put("type", "text").put("text", answer))))).toString()

    @Test fun scalesBoxesToTheScreen() = assertEquals(
        listOf(Translated("I've arrived", Rect(108, 480, 540, 720))),
        Gemini.parse(
            response("""{"items":[{"box_2d":[200,100,300,500],"english":" I've arrived "}]}"""), 1080, 2400
        )
    )

    @Test fun dropsUnusableItems() = assertEquals(
        emptyList<Translated>(),
        Gemini.parse(
            response("""{"items":[{"box_2d":[1,2],"english":"a"},{"box_2d":[5,5,5,9],"english":"b"},{"box_2d":[1,1,9,9],"english":""},{"english":"c"}]}"""),
            100, 100
        )
    )

    @Test fun rejectsAnAnswerThatIsntJson() {
        assertThrows(org.json.JSONException::class.java) { Gemini.parse(response("Sorry"), 1, 1) }
    }

    @Test fun asksGoogleNotToStoreThePicture() {
        val request = Gemini.request("abc")
        assertFalse(request.getBoolean("store"))
        assertEquals("abc", request.getJSONArray("input").getJSONObject(1).getString("data"))
    }

    @Test fun explainsErrors() {
        assertEquals(Gemini.Problem.BAD_KEY, Gemini.problem(400, """{"reason": "API_KEY_INVALID"}"""))
        assertEquals(Gemini.Problem.LIMIT, Gemini.problem(429, ""))
        assertEquals(Gemini.Problem.BUSY, Gemini.problem(503, ""))
        assertEquals(Gemini.Problem.OTHER, Gemini.problem(400, "bad request"))
    }
}
