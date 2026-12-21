#include "clean.h"

#include <algorithm>
#include <opencv2/imgproc.hpp>

namespace {

// The value below which 1% of the pixels lie (linear between neighbours, like numpy.percentile).
double darkest(const cv::Mat& grey) {
    int count[256] = {};
    for (int y = 0; y < grey.rows; y++) {
        const uchar* row = grey.ptr<uchar>(y);
        for (int x = 0; x < grey.cols; x++) count[row[x]]++;
    }
    const double at = 0.01 * (static_cast<double>(grey.total()) - 1);
    const auto rank = static_cast<int64_t>(at);
    int low = -1;
    int64_t seen = 0;
    for (int v = 0; v < 256; v++) {
        seen += count[v];
        if (low < 0 && seen > rank) low = v;
        if (seen > rank + 1) return low + (v - low) * (at - static_cast<double>(rank));
    }
    return std::max(low, 0);
}

}  // namespace

cv::Mat cleanPhoto(const cv::Mat& rgba) {
    cv::Mat grey;
    cv::cvtColor(rgba, grey, cv::COLOR_RGBA2GRAY);

    // Paper without ink = the background; dividing by it removes shadows and uneven light.
    const int k = std::max(15, std::max(grey.rows, grey.cols) / 40) | 1;
    const int ks = std::max(5, k / 4) | 1;
    cv::Mat paper;
    cv::resize(grey, paper, cv::Size(), 0.25, 0.25, cv::INTER_AREA);
    cv::morphologyEx(paper, paper, cv::MORPH_CLOSE, cv::getStructuringElement(cv::MORPH_ELLIPSE, {ks, ks}));
    cv::GaussianBlur(paper, paper, {ks * 2 + 1, ks * 2 + 1}, 0);
    cv::resize(paper, paper, grey.size(), 0, 0, cv::INTER_LINEAR);
    cv::max(paper, 1, paper);
    cv::divide(grey, paper, grey, 255);

    // Darkest 1% becomes near black. Capped at 170 so an empty or very faint page doesn't turn into noise.
    const double lo = std::min(darkest(grey), 170.0);
    uchar curve[256];
    for (int v = 0; v < 256; v++) curve[v] = static_cast<uchar>(std::clamp((v - lo) * 255.0 / (250.0 - lo), 0.0, 255.0));
    cv::LUT(grey, cv::Mat(1, 256, CV_8U, curve), grey);
    return grey;
}
