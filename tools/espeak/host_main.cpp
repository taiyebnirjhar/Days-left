#include "phonemize.h"
#include <cstdio>
#include <iostream>
#include <string>
int main(int argc, char **argv) {
    if (!piper_init(argv[1], argc > 2 ? argv[2] : "en-us")) { fprintf(stderr, "init failed\n"); return 1; }
    std::string line;
    while (std::getline(std::cin, line)) {
        auto s = piper_phonemize(line, argc > 2 ? argv[2] : "en-us");
        for (auto &sent : s) { for (size_t i = 0; i < sent.size(); i++) printf("%s%d", i ? "," : "", sent[i]); printf(";"); }
        printf("\n"); fflush(stdout);
    }
}
