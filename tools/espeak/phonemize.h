// Text -> IPA phonemes for Piper voices, the way piper-phonemize does it with espeak-ng (clause by clause, punctuation put back).
#pragma once
#include <string>
#include <vector>

// One entry per sentence; each entry is the Unicode codepoints of the phoneme string.
std::vector<std::vector<int>> piper_phonemize(const std::string &utf8text, const std::string &voice);
bool piper_init(const char *dataDir, const char *voice);
