// Dev tool: cleans a raw RGBA image (width height on the command line, pixels on stdin) and writes the grey page to stdout,
// so tools/receipt-model/photo_parity.py can compare the app's code with the measured Python version.
#include <cstdio>
#include <cstdlib>

#include "clean.h"

int main(int argc, char** argv) {
    if (argc != 3) return 2;
    cv::Mat rgba(std::atoi(argv[2]), std::atoi(argv[1]), CV_8UC4);
    if (std::fread(rgba.data, 1, rgba.total() * 4, stdin) != rgba.total() * 4) return 1;
    const cv::Mat page = cleanPhoto(rgba);
    return std::fwrite(page.data, 1, page.total(), stdout) == page.total() ? 0 : 1;
}
