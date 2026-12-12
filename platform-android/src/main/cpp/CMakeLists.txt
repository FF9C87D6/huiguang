cmake_minimum_required(VERSION 3.22.1)
project("huiguang_llama" C CXX)

# ---------------------------------------------------------------------------
# P7 runtime: build llama.cpp + libmtmd from the vendored source and link
# everything into libhuiguang_llama.so.
#
# NOTE (2026-12-06): this runtime LOADS and RUNS correctly, but Xiaomi-OCR-0
# (Qwen3.5 0.8B, a hybrid SSM/full-attention model) decodes at ~16 s/token on
# CPU regardless of context size / batch size. Verified identical with 元宝's
# own prebuilt .so and with their llamasrc tree, so it is a llama.cpp CPU-kernel
# limitation for this brand-new architecture, not our integration. See
# 交接/08-P7-运行-交接.md for the full diagnosis and the model options.
# ---------------------------------------------------------------------------

set(LLAMA_BUILD_TESTS OFF CACHE BOOL "" FORCE)
set(LLAMA_BUILD_EXAMPLES OFF CACHE BOOL "" FORCE)
set(LLAMA_BUILD_TOOLS OFF CACHE BOOL "" FORCE)
set(LLAMA_BUILD_COMMON OFF CACHE BOOL "" FORCE)
set(LLAMA_BUILD_MTMD ON CACHE BOOL "" FORCE)
set(LLAMA_BUILD_SERVER OFF CACHE BOOL "" FORCE)
set(LLAMA_BUILD_APP OFF CACHE BOOL "" FORCE)
set(LLAMA_CURL OFF CACHE BOOL "" FORCE)
set(LLAMA_OPENSSL OFF CACHE BOOL "" FORCE)
set(GGML_NATIVE OFF CACHE BOOL "" FORCE)
# 2026-12-06 (P7-1 speed probe): with GGML_NATIVE OFF and no ARM arch, ggml falls
# back to the armv8-a baseline and the runtime reports only
# "NEON | FMA | LLAMAFILE | REPACK" -- no DOTPROD / MATMUL_INT8, i.e. the 4-bit
# matmul runs on the scalar path. All target devices are armv8.2+ with dotprod
# and i8mm (Snapdragon 8 Gen 2 / Dimensity 9xxx), so pin the arch here.
set(GGML_CPU_ARM_ARCH "armv8.2-a+dotprod+i8mm" CACHE STRING "" FORCE)
set(GGML_OPENMP OFF CACHE BOOL "" FORCE)
set(GGML_BACKEND_DL OFF CACHE BOOL "" FORCE)
set(GGML_VULKAN OFF CACHE BOOL "" FORCE)

add_subdirectory(llama.cpp-master)

add_library(huiguang_llama SHARED llama_bridge.cpp)
target_compile_features(huiguang_llama PRIVATE cxx_std_17)
target_include_directories(huiguang_llama PRIVATE
        ${CMAKE_CURRENT_SOURCE_DIR}/llama.cpp-master/include
        ${CMAKE_CURRENT_SOURCE_DIR}/llama.cpp-master/ggml/include
        ${CMAKE_CURRENT_SOURCE_DIR}/llama.cpp-master/tools/mtmd)
target_link_libraries(huiguang_llama mtmd llama ggml-base ggml-cpu)
target_link_options(huiguang_llama PRIVATE "-Wl,-z,max-page-size=16384")

find_library(LOG_LIB log)
if(LOG_LIB)
    target_link_libraries(huiguang_llama ${LOG_LIB})
endif()
