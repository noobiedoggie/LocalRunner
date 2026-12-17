cmake_minimum_required(VERSION 3.22.1)
project(sd C CXX)

set(CMAKE_CXX_STANDARD 17)
set(CMAKE_POSITION_INDEPENDENT_CODE ON)

# stable-diffusion.cpp carries its own ggml. It is linked statically and kept private to libsd.so
# (--exclude-libs) so it never clashes with the llama.cpp ggml loaded by the chat engine.
set(BUILD_SHARED_LIBS OFF CACHE BOOL "" FORCE)
set(SD_BUILD_EXAMPLES OFF CACHE BOOL "" FORCE)
set(SD_BUILD_SHARED_LIBS OFF CACHE BOOL "" FORCE)
set(SD_WEBP OFF CACHE BOOL "" FORCE)
set(SD_WEBM OFF CACHE BOOL "" FORCE)
set(SD_OPENSSL OFF CACHE BOOL "" FORCE)
set(GGML_NATIVE OFF CACHE BOOL "" FORCE)
set(GGML_OPENMP OFF CACHE BOOL "" FORCE)
if(ANDROID)
    set(GGML_CPU_ARM_ARCH "armv8.2-a+dotprod+fp16" CACHE STRING "" FORCE)
endif()

include(FetchContent)
set(SD_CPP_TAG master-1254-25168e5 CACHE STRING "stable-diffusion.cpp tag")
FetchContent_Declare(sdcpp
    GIT_REPOSITORY https://github.com/leejet/stable-diffusion.cpp.git
    GIT_TAG ${SD_CPP_TAG}
    GIT_SHALLOW TRUE
    GIT_SUBMODULES ggml)
FetchContent_MakeAvailable(sdcpp)

add_library(sd SHARED sd.cpp)
target_link_libraries(sd stable-diffusion android log)
target_link_options(sd PRIVATE "-Wl,--exclude-libs,ALL")
