#include "phonemize.h"
#include <espeak-ng/speak_lib.h>
#include <mutex>

// from espeak-ng's translate.h (not installed with the library)
static const int CLAUSE_INTONATION_FULL_STOP = 0x00000000, CLAUSE_INTONATION_COMMA = 0x00001000, CLAUSE_INTONATION_QUESTION = 0x00002000,
                 CLAUSE_INTONATION_EXCLAMATION = 0x00003000, CLAUSE_TYPE_CLAUSE = 0x00040000, CLAUSE_TYPE_SENTENCE = 0x00080000;
static const int CLAUSE_PERIOD = 40 | CLAUSE_INTONATION_FULL_STOP | CLAUSE_TYPE_SENTENCE;
static const int CLAUSE_COMMA = 20 | CLAUSE_INTONATION_COMMA | CLAUSE_TYPE_CLAUSE;
static const int CLAUSE_QUESTION = 40 | CLAUSE_INTONATION_QUESTION | CLAUSE_TYPE_SENTENCE;
static const int CLAUSE_EXCLAMATION = 45 | CLAUSE_INTONATION_EXCLAMATION | CLAUSE_TYPE_SENTENCE;
static const int CLAUSE_COLON = 30 | CLAUSE_INTONATION_FULL_STOP | CLAUSE_TYPE_CLAUSE;
static const int CLAUSE_SEMICOLON = 30 | CLAUSE_INTONATION_COMMA | CLAUSE_TYPE_CLAUSE;

static std::mutex g_mu;
static bool g_ok = false;
static std::string g_voice;

bool piper_init(const char *dataDir, const char *voice) {
    std::lock_guard<std::mutex> lk(g_mu);
    if (g_ok) return true;
    int r = espeak_Initialize(AUDIO_OUTPUT_SYNCHRONOUS, 0, dataDir, 0);
    if (r < 0) return false;
    if (espeak_SetVoiceByName(voice) != EE_OK) return false;
    g_voice = voice;
    g_ok = true;
    return true;
}

static void append_utf8(const std::string &s, std::vector<int> &out) {
    for (size_t i = 0; i < s.size();) {
        unsigned char c = s[i];
        int cp, n;
        if (c < 0x80) { cp = c; n = 1; }
        else if ((c >> 5) == 6) { cp = c & 0x1f; n = 2; }
        else if ((c >> 4) == 14) { cp = c & 0x0f; n = 3; }
        else { cp = c & 0x07; n = 4; }
        for (int k = 1; k < n && i + k < s.size(); k++) cp = (cp << 6) | (s[i + k] & 0x3f);
        out.push_back(cp);
        i += n;
    }
}

std::vector<std::vector<int>> piper_phonemize(const std::string &text, const std::string &voice) {
    std::lock_guard<std::mutex> lk(g_mu);
    std::vector<std::vector<int>> sentences;
    if (!g_ok) return sentences;
    if (!voice.empty() && voice != g_voice) {   // each Piper voice was trained on one espeak voice (en-us, en-gb-x-rp)
        if (espeak_SetVoiceByName(voice.c_str()) != EE_OK) return sentences;
        g_voice = voice;
    }
    std::vector<int> cur;
    const char *p = text.c_str();
    while (p != nullptr && *p) {
        int term = 0;
        const char *ph = espeak_TextToPhonemesWithTerminator((const void **) &p, espeakCHARS_UTF8, 0x02 /* IPA */, &term);
        std::string clause = ph ? ph : "";
        // drop language-switch markers such as "(en-gb)"
        std::string clean;
        int depth = 0;
        for (char c : clause) { if (c == '(') depth++; else if (c == ')') { if (depth) depth--; } else if (!depth) clean.push_back(c); }
        append_utf8(clean, cur);
        int punct = term & 0x000FFFFF;
        if (punct == CLAUSE_PERIOD) cur.push_back('.');
        else if (punct == CLAUSE_QUESTION) cur.push_back('?');
        else if (punct == CLAUSE_EXCLAMATION) cur.push_back('!');
        else if (punct == CLAUSE_COMMA) { cur.push_back(','); cur.push_back(' '); }
        else if (punct == CLAUSE_COLON) { cur.push_back(':'); cur.push_back(' '); }
        else if (punct == CLAUSE_SEMICOLON) { cur.push_back(';'); cur.push_back(' '); }
        if ((term & CLAUSE_TYPE_SENTENCE) == CLAUSE_TYPE_SENTENCE) {
            if (!cur.empty()) sentences.push_back(cur);
            cur.clear();
        }
    }
    if (!cur.empty()) sentences.push_back(cur);
    return sentences;
}
