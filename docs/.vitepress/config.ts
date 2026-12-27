import { defineConfig } from 'vitepress'

export default defineConfig({
  title: 'NDI Stage Displays',
  description: 'Forge 1.20.1 wiki — LED walls, cameras, kinetics, and real NDI video in Minecraft.',
  lang: 'en-US',
  base: '/',
  cleanUrls: true,
  ignoreDeadLinks: false,
  sitemap: {
    hostname: 'https://wiki.nailec.fr'
  },
  head: [
    [
      'script',
      {
        defer: '',
        src: 'https://seo.streamlineagency.eu/script.js',
        'data-website-id': '33e56770-2f40-4dc4-958f-22405662d2c0'
      }
    ]
  ],
  themeConfig: {
    siteTitle: 'NDI Stage Displays',
    nav: [
      { text: 'Guide', link: '/guide/install' },
      { text: 'Blocks', link: '/blocks/' },
      { text: 'Kinetics', link: '/kinetics/payloads' },
      { text: 'On the same stage', link: '/stage/' },
      { text: 'Reference', link: '/reference/recipes' },
      { text: 'For Devs', link: '/devs/' },
      { text: 'GitHub', link: 'https://github.com/nanocodium/ndi-displays' }
    ],
    sidebar: [
      {
        text: 'Guide',
        items: [
          { text: 'Install', link: '/guide/install' },
          { text: 'First wall', link: '/guide/first-wall' },
          { text: 'OBS & Resolume', link: '/guide/ndi-software' },
          { text: 'Video processor', link: '/guide/processor' },
          { text: 'Multiplayer', link: '/guide/multiplayer' },
          { text: 'Troubleshooting', link: '/guide/troubleshooting' }
        ]
      },
      {
        text: 'Blocks',
        items: [
          { text: 'Catalog', link: '/blocks/' },
          { text: 'LED Wall Panel', link: '/blocks/led-panel' },
          { text: 'Blow-Through Panel', link: '/blocks/blow-through-panel' },
          { text: 'LED Floor Tile', link: '/blocks/led-floor' },
          { text: 'LED Wall Bumper', link: '/blocks/led-bumper' },
          { text: 'Round LED Screen', link: '/blocks/round-screen' },
          { text: 'Spherical LED Screen', link: '/blocks/sphere-screen' },
          { text: 'Curved LED Screen', link: '/blocks/curved-screen' },
          { text: 'Arched LED Screen', link: '/blocks/arch-screen' },
          { text: 'Cameras', link: '/blocks/cameras' },
          { text: 'Kinetic LED Winch', link: '/blocks/kinetic-winch' },
          { text: 'Camera Winch', link: '/blocks/camera-winch' },
          { text: 'Active Cam', link: '/blocks/active-cam' },
          { text: 'Active Cam Controller', link: '/blocks/active-cam-controller' },
          { text: 'Chain Hoist', link: '/blocks/chain-hoist' },
          { text: 'Video Projector', link: '/blocks/projector' },
          { text: 'Classroom Projector', link: '/blocks/classroom-projector' },
          { text: 'Projection Screen', link: '/blocks/projection-screen' },
          { text: 'Winch Park Monitor', link: '/blocks/winch-park-monitor' },
          { text: 'NDI Router', link: '/blocks/ndi-router' },
          { text: 'Multiview Monitor', link: '/blocks/multiview' },
          { text: 'Vision Switcher', link: '/blocks/vision-switcher' },
          { text: 'Pro Monitor', link: '/blocks/pro-monitor' },
          { text: 'Ultrawide Monitor', link: '/blocks/ultrawide-monitor' },
          { text: 'Computer', link: '/blocks/computer' },
          { text: 'Web Terminal', link: '/blocks/web-terminal' },
          { text: 'Halogen Work Light', link: '/blocks/worklight' }
        ]
      },
      {
        text: 'Items',
        items: [
          { text: 'NDI Configuration Card', link: '/items/ndi-config-card' },
          { text: 'Handheld Camera', link: '/items/handheld-camera' },
          { text: 'Shoulder Camera', link: '/items/shoulder-camera' },
          { text: 'NDI Drone', link: '/items/drone' },
          { text: 'Camera Remote', link: '/items/camera-remote' },
          { text: 'Hoist Remote', link: '/items/hoist-remote' },
          { text: 'Projection Screen Remote', link: '/items/screen-remote' },
          { text: 'Work Light Remote', link: '/items/worklight-remote' }
        ]
      },
      {
        text: 'Kinetics',
        items: [
          { text: 'Payloads', link: '/kinetics/payloads' },
          { text: 'DMX maps', link: '/kinetics/dmx' }
        ]
      },
      {
        text: 'On the same stage',
        items: [
          { text: 'Overview', link: '/stage/' },
          { text: 'Extra Lights', link: '/stage/extra-lights' },
          { text: 'RackWorks', link: '/stage/rackworks' }
        ]
      },
      {
        text: 'Reference',
        items: [
          { text: 'Recipes', link: '/reference/recipes' },
          { text: 'Native resolution', link: '/reference/native-resolution' },
          { text: 'Client config', link: '/reference/config' },
          { text: 'Integrations', link: '/reference/integrations' },
          { text: 'Changelog', link: '/reference/changelog' }
        ]
      },
      {
        text: 'For developers',
        items: [
          { text: 'Overview', link: '/devs/' },
          { text: 'Contributing', link: '/devs/contributing' },
          { text: 'Interop & API', link: '/devs/interop' },
          { text: 'Test engine', link: '/devs/testing' }
        ]
      }
    ],
    search: {
      provider: 'local'
    },
    outline: [2, 3],
    socialLinks: [
      { icon: 'github', link: 'https://github.com/nanocodium/ndi-displays' }
    ],
    footer: {
      message: 'Forge 1.20.1 · NDI SDK v5 / v6 · MIT License',
      copyright: 'NDI® is a registered trademark of Vizrt NDI AB. This project is not affiliated with Vizrt.'
    },
    editLink: {
      pattern: 'https://github.com/nanocodium/ndi-displays/edit/main/docs/:path',
      text: 'Edit this page'
    }
  }
})
