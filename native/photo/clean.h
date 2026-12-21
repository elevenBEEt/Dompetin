// The gentle clean-up of ADR 0011: removes shadows and lifts faded print, keeps size and layout so that a price sits in
// the same place as in the original photo. tools/receipt-model/cleanup.py is the version the measurements were made with.
#pragma once
#include <opencv2/core.hpp>

// rgba: 8-bit, 4 channels (an Android bitmap). Returns an 8-bit grey page of the same size.
cv::Mat cleanPhoto(const cv::Mat& rgba);
