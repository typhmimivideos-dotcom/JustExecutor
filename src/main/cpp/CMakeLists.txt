cmake_minimum_required(VERSION 3.22)
project(omega_native LANGUAGES CXX)

add_library(omega_native SHARED omega_native.cpp)

target_compile_options(omega_native PRIVATE -O2 -fvisibility=hidden -fPIC)
target_link_libraries(omega_native PRIVATE log)

set_target_properties(omega_native PROPERTIES
    POSITION_INDEPENDENT_CODE ON
    LIBRARY_OUTPUT_DIRECTORY ${CMAKE_BINARY_DIR}/out
)
