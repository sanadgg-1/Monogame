using Microsoft.Xna.Framework;
using Microsoft.Xna.Framework.Graphics;
using Microsoft.Xna.Framework.Input;
using SharpDX.DirectWrite;
using SharpDX.Win32;

namespace Monogame
{
    public class Game1 : Game
    {
        private GraphicsDeviceManager _graphics;
        private SpriteBatch _spriteBatch;
        private Texture2D _logo;
        private int _logoXPos = 100;
        private int _logoYPos = 100;
        private int _dx = 2;
        private int _dy = 2;
        private const int _logoWidth = 150;
        private const int _logoHeight = 150;
        public Game1()
        {
            _graphics = new GraphicsDeviceManager(this);
            Content.RootDirectory = "Content";
            IsMouseVisible = true;
            _graphics.PreferredBackBufferWidth = 800;
            _graphics.PreferredBackBufferHeight = 600;
        }

        protected override void Initialize()
        {
            // TODO: Add your initialization logic here

            base.Initialize();
        }

        protected override void LoadContent()
        {
            _spriteBatch = new SpriteBatch(GraphicsDevice);

            // TODO: use this.Content to load your game content here
            _logo = Content.Load<Texture2D>("csimage");
        }

        protected override void Update(GameTime gameTime)
        {
            if (GamePad.GetState(PlayerIndex.One).Buttons.Back == ButtonState.Pressed || Keyboard.GetState().IsKeyDown(Keys.Escape))
                Exit();
            KeyboardState state = Keyboard.GetState();
            if (_logoXPos < 800)
            {
                if (state.IsKeyDown(Keys.Left))
                {
                    _logoXPos -= 2;
                }
                else if (state.IsKeyDown(Keys.Right))
                {
                    _logoXPos += 2;
                }
            } else if (_logoYPos < 600) {
             else if (state.IsKeyDown(Keys.Up))
                {
                    _logoYPos -= 2;
                } else if (state.IsKeyDown(Keys.Down))
                {
                    _logoYPos += 2;
                }
            }
            else
            {
            }
            int maxX = 800 - _logoWidth;
            int maxY = 600 - _logoHeight;

                // TODO: Add your update logic here


                // In Update
                /*_logoXPos += _dx;
                _logoYPos += _dy;

                int maxX = _graphics.PreferredBackBufferWidth - _logoWidth;   
                int maxY = _graphics.PreferredBackBufferHeight - _logoHeight; 
                if (_logoXPos < 0)
                {
                    _logoXPos = 0;
                    _dx = -_dx;
                }
                else if (_logoXPos > maxX)
                {
                    _logoXPos = maxX;
                    _dx = -_dx;
                }

                // Bounce Y
                if (_logoYPos < 0)
                {
                    _logoYPos = 0;
                    _dy = -_dy;
                }
                else if (_logoYPos > maxY)
                {
                    _logoYPos = maxY;
                    _dy = -_dy;
                }
                */

                base.Update(gameTime);
        }

        protected override void Draw(GameTime gameTime)
        {
            GraphicsDevice.Clear(Color.CornflowerBlue);

            // TODO: Add your drawing code here
            _spriteBatch.Begin();
            /* drawing */

            _spriteBatch.Draw(_logo, new Rectangle(_logoXPos,_logoYPos,50,50), Color.White);
            _spriteBatch.End();
            base.Draw(gameTime);
            
        }
    }
}
