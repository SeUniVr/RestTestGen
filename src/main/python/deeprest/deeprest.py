import sys

from stable_baselines3 import PPO
from api_env import ApiEnv

EPISODE_LENGTH_MULTIPLIER = 20

env = ApiEnv()
env.reset()

# Steps between two updates of the policy, proportional to the number of possible actions
steps = EPISODE_LENGTH_MULTIPLIER * env.actions_count

# Rounded up to a multiple of 64 (the mini batch size of PPO)
if steps % 64 != 0:
    steps = steps - (steps % 64) + 64

model = PPO(
    policy='MlpPolicy',
    env=env,
    verbose=1,
    n_steps=steps
)

# Learn until RestTestGen ends: stopping earlier would leave it waiting for the next action
model.learn(total_timesteps=sys.maxsize)
