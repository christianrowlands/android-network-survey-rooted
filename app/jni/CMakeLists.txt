cmake_minimum_required(VERSION 3.22.1)
project(revealers C)

# This is an executable, but only files named lib*.so are packaged in the APK and unpacked when it is installed
add_executable(shannon_revealer shannon_revealer.c dm_daemon.c)
target_compile_options(shannon_revealer PRIVATE -Wall -Wextra -Werror)
target_link_libraries(shannon_revealer log)
set_target_properties(shannon_revealer PROPERTIES PREFIX "lib" SUFFIX ".so")

# This only checks that the source still compiles. The APK contains the prebuilt libs/arm64-v8a/libdiag_revealer.so
add_executable(diag_revealer diag_revealer.c)
target_link_libraries(diag_revealer log)
