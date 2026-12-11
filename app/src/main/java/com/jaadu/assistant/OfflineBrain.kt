package com.jaadu.assistant

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Small deterministic offline knowledge and calculator layer used before any optional LLM. */
object OfflineBrain {
    fun answer(question: String): String {
        val raw = question.trim()
        if (raw.isEmpty()) return ""
        val q = raw.lowercase(Locale.ROOT)
            .replace("?", " ").replace("!", " ").replace(".", " ")
            .replace(Regex("\\s+"), " ").trim()

        if (q.contains("समय") || q.contains("कितने बजे") || q.contains("time") || q.contains("kitne baje")) {
            return "अभी " + SimpleDateFormat("hh:mm a", Locale("hi", "IN")).format(Date()) + " बज रहे हैं।"
        }
        if (Regex("\\b(date|today|day)\\b").containsMatchIn(q) || q.contains("तारीख") || q.contains("आज कौन सा दिन") || q.contains("aaj ka din")) {
            return "आज " + SimpleDateFormat("EEEE, dd MMMM yyyy", Locale("hi", "IN")).format(Date()) + " है।"
        }
        calculate(q)?.let { return it }

        val facts = listOf(
            listOf("capital of india", "india ki capital", "भारत की राजधानी", "नई दिल्ली भारत की राजधानी है।"),
            listOf("capital of france", "france ki capital", "फ्रांस की राजधानी", "फ्रांस की राजधानी पेरिस है।"),
            listOf("capital of japan", "जापान की राजधानी", "जापान की राजधानी टोक्यो है।"),
            listOf("national animal of india", "भारत का राष्ट्रीय पशु", "भारत का राष्ट्रीय पशु बाघ है।"),
            listOf("national bird of india", "भारत का राष्ट्रीय पक्षी", "भारत का राष्ट्रीय पक्षी मोर है।"),
            listOf("national flower of india", "भारत का राष्ट्रीय फूल", "भारत का राष्ट्रीय फूल कमल है।"),
            listOf("national anthem of india", "भारत का राष्ट्रगान", "भारत का राष्ट्रगान जन गण मन है।"),
            listOf("currency of india", "भारत की मुद्रा", "भारत की मुद्रा भारतीय रुपया है।"),
            listOf("largest planet", "सबसे बड़ा ग्रह", "बृहस्पति सौरमंडल का सबसे बड़ा ग्रह है।"),
            listOf("red planet", "लाल ग्रह", "मंगल को लाल ग्रह कहा जाता है।"),
            listOf("closest planet to sun", "सूर्य के सबसे पास ग्रह", "बुध सूर्य के सबसे पास का ग्रह है।"),
            listOf("water formula", "chemical formula of water", "पानी का सूत्र", "पानी का रासायनिक सूत्र H₂O है।"),
            listOf("formula of water", "पानी का रासायनिक सूत्र", "पानी का रासायनिक सूत्र H₂O है।"),
            listOf("chemical symbol of oxygen", "oxygen symbol", "ऑक्सीजन का संकेत", "ऑक्सीजन का रासायनिक संकेत O है।"),
            listOf("human heart chambers", "दिल में कितने chamber", "हृदय में कितने कक्ष", "मानव हृदय में चार कक्ष होते हैं।"),
            listOf("how many bones in adult", "adult human bones", "इंसान के शरीर में कितनी हड्डियां", "एक वयस्क मानव शरीर में सामान्यतः 206 हड्डियाँ होती हैं।"),
            listOf("who wrote ramayana", "रामायण किसने लिखी", "परंपरा के अनुसार रामायण के रचयिता महर्षि वाल्मीकि हैं।"),
            listOf("who wrote mahabharata", "महाभारत किसने लिखी", "महाभारत के रचयिता महर्षि वेदव्यास माने जाते हैं।"),
            listOf("how many continents", "महाद्वीप कितने", "दुनिया में सात महाद्वीप हैं।"),
            listOf("how many oceans", "महासागर कितने", "दुनिया में सामान्यतः पाँच महासागर माने जाते हैं।"),
            listOf("days in a week", "एक सप्ताह में कितने दिन", "एक सप्ताह में सात दिन होते हैं।"),
            listOf("months in a year", "एक साल में कितने महीने", "एक वर्ष में बारह महीने होते हैं।"),
            listOf("earth revolves around", "पृथ्वी किसके चक्कर लगाती", "पृथ्वी सूर्य की परिक्रमा करती है।"),
            listOf("earth satellite", "पृथ्वी का प्राकृतिक उपग्रह", "चंद्रमा पृथ्वी का प्राकृतिक उपग्रह है।"),
            listOf("sun is a star", "सूर्य क्या है", "सूर्य एक तारा है।"),
            listOf("sky blue", "आसमान नीला क्यों", "आसमान नीला दिखाई देता है क्योंकि वायुमंडल में हवा के अणु सूर्य के नीले प्रकाश को अन्य रंगों की तुलना में अधिक बिखेरते हैं।"),
            listOf("what is ai", "artificial intelligence", "एआई क्या है", "Artificial Intelligence यानी AI ऐसी तकनीक है जिसमें कंप्यूटर सीखने, भाषा समझने, पैटर्न पहचानने और निर्णय जैसे काम कर सकते हैं।"),
            listOf("what is cpu", "cpu kya hai", "सीपीयू क्या है", "CPU कंप्यूटर का मुख्य प्रोसेसर है, जो निर्देशों को execute करता है।"),
            listOf("what is ram", "ram kya hai", "रैम क्या है", "RAM अस्थायी working memory है। डिवाइस बंद होने पर इसमें रखा डेटा सामान्यतः मिट जाता है।"),
            listOf("what is internet", "internet kya hai", "इंटरनेट क्या है", "इंटरनेट दुनिया भर के कंप्यूटर और डिवाइस को जोड़ने वाला नेटवर्क है।"),
            listOf("what is html", "html kya hai", "एचटीएमएल क्या है", "HTML वेब पेज की संरचना बनाने वाली markup language है।"),
            listOf("what is javascript", "javascript kya hai", "जावास्क्रिप्ट क्या है", "JavaScript वेब पेज और ऐप में interaction तथा logic बनाने वाली programming language है।"),
            listOf("what is android", "android kya hai", "एंड्रॉयड क्या है", "Android एक Linux-kernel आधारित mobile operating system है, जिसे Google lead करता है।")
        )
        for (fact in facts) {
            val answer = fact.last()
            if (fact.dropLast(1).any { key -> q.contains(key) }) return answer
        }

        if (q.contains("hello") || q.contains("नमस्ते") || q.contains("namaste") || q.contains("hi jaadu") || q.contains("hey jaadu")) {
            return "नमस्ते! JAADU सुन रहा है। बताइए, मैं क्या मदद करूँ?"
        }
        if (q.contains("who are you") || q.contains("tum kaun ho") || q.contains("तुम कौन हो") || q.contains("आप कौन हो")) {
            return "मैं JAADU हूँ, आपका personal AI assistant. मैं offline basic knowledge, quiz, calculation और phone commands में मदद कर सकता हूँ।"
        }
        if (q.contains("how are you") || q.contains("कैसे हो") || q.contains("kaise ho")) return "मैं बढ़िया हूँ और आपकी मदद के लिए तैयार हूँ।"
        if (q.contains("thank") || q.contains("धन्यवाद") || q.contains("शुक्रिया")) return "आपका स्वागत है।"
        return ""
    }

    private fun calculate(q: String): String? {
        val normalized = q.replace(Regex("""(\\d+(?:\\.\\d+)?)\\s+में से\\s+(\\d+(?:\\.\\d+)?)\\s+घटाओ""")) {
                "${it.groupValues[1]} - ${it.groupValues[2]}"
            }
            .replace("plus", "+").replace("जोड़", "+").replace("जमा", "+")
            .replace("minus", "-").replace("घटा", "-").replace("माइनस", "-")
            .replace("multiplied by", "*").replace("multiply", "*").replace("times", "*").replace("गुणा", "*")
            .replace("divided by", "/").replace("divide", "/").replace("भाग", "/")
        val match = Regex("(?:what is |calculate | कितने होते हैं )?(-?\\d+(?:\\.\\d+)?)\\s*([+*/-])\\s*(-?\\d+(?:\\.\\d+)?)").find(normalized)
            ?: return null
        val a = match.groupValues[1].toDoubleOrNull() ?: return null
        val b = match.groupValues[3].toDoubleOrNull() ?: return null
        val result = when (match.groupValues[2]) {
            "+" -> a + b
            "-" -> a - b
            "*" -> a * b
            "/" -> if (b == 0.0) return "शून्य से भाग नहीं दिया जा सकता।" else a / b
            else -> return null
        }
        val shown = if (result % 1.0 == 0.0) result.toLong().toString() else String.format(Locale.US, "%.4f", result).trimEnd('0').trimEnd('.')
        return "जवाब है $shown।"
    }
}
