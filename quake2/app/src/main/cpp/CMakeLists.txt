# Sestaví engine Yamagi Quake II, hru a renderer OpenGL ES 3 pro Android.
# Stejný soubor jde použít i na Linuxu, kde slouží k testování ovládání.
cmake_minimum_required(VERSION 3.16)
project(quake2 C)

set(ZDROJE "${CMAKE_CURRENT_LIST_DIR}/../../../../zdroje" CACHE PATH "Složka se zdroji enginu a SDL")
set(YQ2 "${ZDROJE}/yquake2")
set(SRC "${YQ2}/src")
set(REF "${SRC}/client/refresh")

set(CMAKE_C_STANDARD 11)
set(CMAKE_POSITION_INDEPENDENT_CODE ON)

if(ANDROID)
	# Android 15+ používá i paměťové stránky o velikosti 16 KB. Platí i pro SDL.
	add_link_options(-Wl,-z,max-page-size=16384 -Wl,--no-undefined)
endif()

set(SDL_SHARED ON CACHE BOOL "" FORCE)
set(SDL_STATIC OFF CACHE BOOL "" FORCE)
set(SDL_TEST_LIBRARY OFF CACHE BOOL "" FORCE)
set(SDL_CAMERA OFF CACHE BOOL "" FORCE)
add_subdirectory("${ZDROJE}/SDL" SDL EXCLUDE_FROM_ALL)

# -fno-strict-aliasing a -fwrapv vyžaduje kód Quake 2.
add_compile_options(-Wall -fno-strict-aliasing -fwrapv -fvisibility=hidden -fsigned-char)
add_compile_definitions(USE_SDL3 NOUNCRYPT YQ2_TOUCH)

if(ANDROID)
	add_compile_definitions(YQ2OSTYPE="Android" YQ2ARCH="${ANDROID_ABI}" IOAPI_NO_64)
else()
	add_compile_definitions(YQ2OSTYPE="Linux" YQ2ARCH="${CMAKE_SYSTEM_PROCESSOR}")
endif()

# Herní logika
file(GLOB_RECURSE HRA CONFIGURE_DEPENDS "${SRC}/game/*.c")
add_library(game SHARED ${HRA}
	"${SRC}/common/shared/flash.c" "${SRC}/common/shared/rand.c" "${SRC}/common/shared/shared.c")
target_link_libraries(game m)

# Renderer
file(GLOB GL3 CONFIGURE_DEPENDS "${REF}/gl3/*.c")
add_library(ref_gles3 SHARED ${GL3}
	"${REF}/gl3/glad-gles3/src/glad.c"
	"${REF}/files/common.c" "${REF}/files/models.c" "${REF}/files/pcx.c"
	"${REF}/files/stb.c" "${REF}/files/surf.c" "${REF}/files/wal.c" "${REF}/files/pvs.c"
	"${SRC}/common/shared/shared.c" "${SRC}/common/md4.c" "${SRC}/backends/unix/shared/hunk.c")
target_include_directories(ref_gles3 PRIVATE "${REF}/gl3/glad-gles3/include")
target_compile_definitions(ref_gles3 PRIVATE YQ2_GL3_GLES3=1 YQ2_GL3_GLES=1)
target_link_libraries(ref_gles3 SDL3::SDL3 m)

# Engine
file(GLOB ENGINE CONFIGURE_DEPENDS
	"${SRC}/client/*.c" "${SRC}/client/menu/*.c" "${SRC}/client/sound/*.c"
	"${SRC}/common/*.c" "${SRC}/common/unzip/*.c" "${SRC}/common/unzip/miniz/*.c"
	"${SRC}/server/*.c" "${SRC}/backends/generic/*.c")
list(APPEND ENGINE
	"${SRC}/client/input/gyro.c" "${SRC}/client/input/sdl3.c"
	"${SRC}/client/vid/glimp_sdl3.c" "${SRC}/client/vid/vid.c"
	"${SRC}/common/shared/rand.c" "${SRC}/common/shared/shared.c"
	"${SRC}/common/shared/flash.c"
	"${SRC}/backends/unix/main.c" "${SRC}/backends/unix/network.c"
	"${SRC}/backends/unix/signalhandler.c" "${SRC}/backends/unix/system.c"
	"${SRC}/backends/unix/shared/hunk.c"
	q2_touch.c)

if(ANDROID)
	add_library(main SHARED ${ENGINE} q2_android.c)
	target_link_libraries(main SDL3::SDL3 m log dl)
else()
	add_executable(main ${ENGINE} q2_test.c)
	target_link_libraries(main SDL3::SDL3 m dl)
endif()
target_include_directories(main PRIVATE "${SRC}" "${CMAKE_CURRENT_LIST_DIR}")
